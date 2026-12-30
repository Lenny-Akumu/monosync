package ua.monosync.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ua.monosync.core.ai.AiClient
import ua.monosync.core.ai.AiConfig
import ua.monosync.core.ai.AiException
import ua.monosync.core.ai.AiFile
import ua.monosync.core.ai.Chat
import ua.monosync.core.ai.ChatLine
import ua.monosync.core.ai.Chats
import ua.monosync.core.ai.Device
import ua.monosync.core.ai.FinanceChat
import ua.monosync.core.ai.FinanceData
import ua.monosync.core.ai.Plan
import ua.monosync.core.ai.Step
import ua.monosync.core.ai.fits

typealias Undo = suspend () -> Unit

interface ChatHost {
    val device: Device
    suspend fun config(): AiConfig
    suspend fun finance(): FinanceData

    /** Saves one confirmed change and returns the way back. */
    suspend fun apply(s: Step): Undo
    suspend fun load(): List<Chat>
    suspend fun save(all: List<Chat>)
}

/** The conversation with the AI, the same on every device. All calls come from the main thread. */
class ChatDesk(private val scope: CoroutineScope, private val host: ChatHost) {
    var lines by mutableStateOf(listOf<ChatLine>())
    var chats by mutableStateOf(listOf<Chat>())
    var id by mutableStateOf(newId())
        private set
    var draft by mutableStateOf("")
    var busy by mutableStateOf(false)
        private set
    var files by mutableStateOf(listOf<AiFile>())
    /** The rejected card whose mistake the app is asking about. */
    var fixing by mutableStateOf<Int?>(null)
        private set
    private val undo = mutableStateMapOf<String, List<Undo>>()
    /** Stops the dictation once its words are sent. */
    var hush: () -> Unit = {}

    private var talk: Pair<AiClient, FinanceChat>? = null
    private var job: Job? = null
    internal var saving = false
        private set
    private var loaded = false
    private val disk = Mutex()

    private fun newId() = UUID.randomUUID().toString()
    private val waiting get() = lines.indexOfLast { it.plan?.state == Plan.State.WAIT }

    fun load() = scope.launch { ready() }

    private suspend fun ready() = disk.withLock {
        if (loaded) return@withLock
        val old = withContext(Dispatchers.IO) { runCatching { host.load() }.getOrDefault(emptyList()) }
        chats = (chats + old.filter { o -> chats.none { it.id == o.id } }).sortedByDescending { it.at }
        loaded = true
    }

    private fun store() {
        chats = Chats.put(chats, id, lines, System.currentTimeMillis())
        flush()
    }

    private fun flush() = scope.launch { write() }

    private suspend fun write() {
        ready()
        disk.withLock { val all = chats; withContext(Dispatchers.IO + NonCancellable) { runCatching { host.save(all) } } }
    }

    fun attach(f: AiFile) {
        if (files.size >= AiFile.MAX_FILES) return
        val room = MAX_PHOTOS - files.sumOf { it.photos.size }
        if (f.photos.isEmpty() || room > 0) files = files + if (f.photos.size > room) AiFile(f.name, f.photos.take(room), f.text) else f
    }

    fun ask(text: String) {
        val q = text.trim()
        val sent = files
        if (busy || saving || q.isEmpty() && sent.isEmpty()) return
        val at = waiting
        if (at >= 0 && at == lines.lastIndex && sent.isEmpty()) {
            if (YES.matches(q)) return confirm(at)
            if (NO.matches(q)) return decline(at)
        }
        if (at >= 0) talk?.second?.note("The user has not confirmed the last card yet and writes this instead. If it corrects the card, prepare the whole corrected set again")
        hush()
        fixing = null; files = emptyList()
        val before = lines
        lines = lines + ChatLine(true, q, files = sent.map { it.name }, photos = sent.flatMap { it.photos }.take(5))
        busy = true
        lateinit var mine: Job
        mine = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val line = try {
                val config = host.config()
                if (!config.ready) throw AiException("Спершу додай ключ і вибери модель у налаштуваннях ШІ")
                val r = withContext(Dispatchers.IO) {
                    val t = talk ?: config.open().let { c -> c to FinanceChat(c, host.finance(), device = host.device).also { it.reset(Chats.turns(before)) } }.also { if (job === mine) talk = it }
                    t.second.talk(q, sent)
                }
                ChatLine(false, r.cut?.let { "Відповідь обірвалась, тут може бути не все" } ?: r.text, plan = r.plan)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ChatLine(false, e.message ?: e.javaClass.simpleName, error = true)
            }
            ensureActive()
            if (line.plan != null) lines = lines.map { l -> if (l.plan?.state == Plan.State.WAIT) l.copy(plan = l.plan!!.copy(state = Plan.State.OLD)) else l }
            lines = lines + line
            busy = false
            store()
        }
        job = mine
        mine.start()
    }

    /** Changes a chat that may no longer be the open one. */
    private fun edit(chat: String, f: (List<ChatLine>) -> List<ChatLine>) {
        if (chat == id) { lines = f(lines); chats = Chats.put(chats, id, lines, System.currentTimeMillis()) }
        else chats = chats.map { if (it.id == chat) it.copy(lines = f(it.lines)) else it }
    }

    private fun mark(chat: String, plan: Plan, s: Plan.State, error: String? = null) = edit(chat) { all ->
        all.map { l -> if (l.plan?.id == plan.id) l.copy(plan = l.plan!!.copy(state = s)) else l } + listOfNotNull(error?.let { ChatLine(false, it, error = true) })
    }

    fun confirm(i: Int) {
        val plan = lines.getOrNull(i)?.plan ?: return
        if (plan.state != Plan.State.WAIT || busy || saving) return
        val chat = id
        saving = true
        mark(chat, plan, Plan.State.DONE)
        // Closing the page must not leave half of the changes.
        scope.launch { withContext(NonCancellable) {
            val back = ArrayList<Undo>()
            try {
                if (!withContext(Dispatchers.IO) { host.finance().fits(plan) }) {
                    mark(chat, plan, Plan.State.STALE)
                    if (id == chat) talk?.second?.note("The user pressed Yes, but the data had changed meanwhile, so nothing was saved. Look at the current data before preparing it again")
                } else {
                    // Written down first: a card that was accepted must never come back as a question.
                    write()
                    plan.steps.forEach { back += host.apply(it) }
                    undo[plan.id] = back
                    if (id == chat) talk?.second?.note("The user pressed Yes, the changes are saved")
                }
            } catch (e: Exception) {
                back.asReversed().forEach { runCatching { it() } }
                mark(chat, plan, Plan.State.WAIT, e.message ?: e.javaClass.simpleName)
            }
            saving = false
            write()
        } }
    }

    fun decline(i: Int) {
        val plan = lines.getOrNull(i)?.plan ?: return
        if (plan.state != Plan.State.WAIT || busy || saving) return
        mark(id, plan, Plan.State.NO)
        fixing = i
        talk?.second?.note("The user pressed No, nothing was saved. If they say what is wrong, prepare the whole corrected set again")
        flush()
    }

    fun leaveIt() { fixing = null }

    fun canUndo(i: Int) = lines.getOrNull(i)?.plan?.id in undo

    fun back(i: Int) {
        val plan = lines.getOrNull(i)?.plan ?: return
        if (saving || busy) return
        val steps = undo.remove(plan.id) ?: return
        val chat = id
        saving = true
        mark(chat, plan, Plan.State.UNDONE)
        scope.launch { withContext(NonCancellable) {
            val left = steps.asReversed().filter { runCatching { it() }.isFailure }.asReversed()
            if (left.isNotEmpty()) { undo[plan.id] = left; mark(chat, plan, Plan.State.DONE, "Вдалося відмінити не все") }
            if (id == chat) talk?.second?.note(if (left.isEmpty()) "The user undid the saved changes" else "The user undid the saved changes, but ${left.size} of ${steps.size} stayed")
            saving = false
            write()
        } }
    }

    fun stop() {
        if (!busy) return
        job?.cancel(); job = null
        busy = false
        lines = lines + ChatLine(false, "Зупинено", error = true)
        hangUp(); store()
    }

    fun fresh() {
        if (busy) stop()
        hangUp()
        id = newId(); lines = emptyList(); files = emptyList(); fixing = null
    }

    fun open(c: Chat) {
        if (c.id == id) return
        fresh()
        id = c.id; lines = chats.firstOrNull { it.id == c.id }?.lines ?: c.lines
    }

    fun delete(c: Chat) {
        if (c.id == id) fresh()
        chats = chats.filter { it.id != c.id }
        flush()
    }

    /** Another service or key: the talk goes on with it. */
    fun rewire() {
        if (busy) stop() else hangUp()
    }

    /** All the data is being erased. */
    fun wipe() { fresh(); chats = emptyList(); loaded = true; undo.clear(); flush() }

    fun hangUp() {
        job?.cancel(); job = null
        val old = talk?.first ?: return
        talk = null
        // Closing sockets is network work.
        Thread { runCatching { old.close() } }.start()
    }

    private companion object {
        const val MAX_PHOTOS = 10
        val YES = Regex("(так|да|ок|окей|ага|підтверджую|зберігай|все ок|yes|ok|okay|yep|confirm)[.!]*", RegexOption.IGNORE_CASE)
        val NO = Regex("(ні|нє|нет|не треба|no|nope)[.!]*", RegexOption.IGNORE_CASE)
    }
}
