package ua.monosync.core

/** Pages and functions of the app for the search. */
object SearchMap {
    private const val P = 1
    private const val D = 2
    private const val ALL = P or D

    private class Row(val on: Int, val item: SearchItem)

    private fun page(title: String, go: String, words: String, on: Int = ALL, hint: String = "") = Row(on, SearchItem(SearchKind.PAGE, title, hint, words, go, id = "page:$title"))
    private fun tool(title: String, go: String, words: String, on: Int = ALL, hint: String = "", spot: String? = null) = Row(on, SearchItem(SearchKind.TOOL, title, hint, words, go, spot, "tool:$title"))
    /** A row of a settings page: found and shown under the same name. */
    private fun row(title: String, go: String, hint: String, words: String, on: Int = ALL) = tool(title, go, words, on, hint, title)

    private const val SET = "Налаштування"
    private const val LOOK = "Налаштування → Оформлення"
    private const val VIEW = "Налаштування → Вигляд"

    private val rows = listOf(
        page("Головна", "home", "home main баланс balance старт огляд"),
        page("Операції", "operations", "operations транзакції витрати платежі покупки списання історія transactions payments history"),
        page("Аналітика", "analytics", "analytics статистика графік графіки діаграма прогноз витрати доходи місяць statistics chart forecast"),
        page("Картки", "cards", "cards картка рахунки рахунок готівка порядок accounts cash"),
        page("Банки", "jars", "jars банка накопичення скарбничка заощадження ціль savings goal"),
        page("Кредити", "loans", "loans credits кредит оплата частинами розстрочка іпотека борг позика installments debt mortgage"),
        page("Мітки", "marks", "labels tags мітка позначка тег подорож поїздка проєкт ремонт label trip project"),
        page("Мені винні", "debts", "debts борг борги винен розділити чек рахунок порівну компанія позичив позика боржник додати борг split bill owe"),
        page("Підписки", "subscriptions", "subscriptions підписка регулярні платежі календар recurring calendar"),
        page("Мої банки", "banks", "banks банк приват моно monobank токен виписка імпорт statement import token"),
        page("Налаштування", "settings", "settings параметри опції options preferences"),
        page("Чат з ШІ", "chat", "chat ai ші аі gpt помічник бот assistant запитати"),
        page("Сповіщення", "inbox", "notifications inbox вхідні пуш новини", P),
        page("Статистика за тиждень", "week", "week тиждень підсумок summary"),
        page("Рік у грошах", "year", "year wrapped finance підсумки року врапед музика"),

        tool("Додати витрату", "add:expense", "нова операція покупка записати внести add expense new"),
        tool("Додати надходження", "add:income", "новий дохід записати поповнення add income"),
        tool("Додати переказ", "add:transfer", "новий переказ між картками зняти готівку add transfer"),
        tool("Сканувати чек", "scan", "чек фото камера квитанція розпізнати receipt scan photo"),
        tool("Додати готівку", "cash", "нова картка для готівки гаманець cash wallet add"),
        tool("Додати кредит", "loan", "новий кредит оплата частинами розстрочка add loan"),
        tool("Конвертер валют", "rates", "курс курси валюта валюти долар долари євро злотий фунт франк обмін usd eur pln gbp chf exchange converter rate"),
        tool("Бюджети", "budgets", "бюджет ліміт ліміти планування budget limit", hint = "Ліміти за категоріями на місяць"),
        tool("Зарплата", "salary", "зп аванс дохід ставка день salary payday advance", hint = "Сума й дні, щоб застосунок і ШІ впізнавали її самі"),
        tool("Категорії та правила", "categories", "категорія правило іконка категорії створити category rule icon", P, "Звідки беруться категорії і чого навчився застосунок"),
        tool("Категорії", "budgets", "категорія власна іконка створити category icon", D, "Ліміти на місяць, власні категорії та їхні іконки"),
        tool("Google Drive", "drive", "гугл драйв диск хмара копія cloud backup"),
        tool("Резервна копія", "backup", "бекап відновити зберегти перенести backup restore"),
        tool("Експорт операцій", "export", "excel ексель pdf xlsx файл звіт export report", hint = "Excel або PDF за будь-який період"),
        tool("Синхронізувати зараз", "sync", "оновити операції монобанк sync refresh"),
        tool("Синхронізація з ПК", "devices", "комп'ютер ноутбук пристрій qr під'єднати computer pair device", P),
        tool("Синхронізація з телефоном", "devices", "телефон пристрій qr під'єднати phone pair device", D),
        tool("Notion", "notion", "ноушн ноушен база синхронізація database", P),
        tool("ШІ-помічник", "ai", "ші аі ai ключ api модель сервіс gemini claude openai gpt key model", hint = "Сервіс, ключ і модель для чату та чеків"),
        tool("Журнал сповіщень", "log", "лог сирі пуш log raw", P),
        tool("Журнал помилок", "errors", "помилка не працює збій error log", P),
        row("Мова", "settings", SET, "українська англійська english language translate переклад", P),
        row("Мова", "appearance", VIEW, "українська англійська english language translate переклад", D),
        row("Оновлення", "settings", SET, "оновити застосунок версія нова update version", P),
        tool("Оновлення", "app", "оновити застосунок версія нова update version", D, SET),
        row("Доступ до сповіщень", "settings", SET, "дозвіл пуші notification access permission", P),
        row("Оптимізація батареї", "settings", SET, "акумулятор фон battery background", P),
        row("Підтверджувати записи", "settings", SET, "сповіщення після операції confirm", P),
        row("Підсумок тижня", "settings", SET, "сповіщення неділя weekly", P),
        row("Попереджати про дивне", "settings", SET, "подвійне списання підозріле warning unusual", P),
        row("Пропонувати фото чека", "settings", SET, "чек фото receipt", P),
        row("Пропонувати фото чека", "app", SET, "чек фото receipt", D),
        row("Віджети", "settings", SET, "віджет головний екран widget", P),
        row("Нагадувати про списання", "subscriptions", "Підписки", "нагадування сповіщення підписка remind", P),
        tool("Оформлення", "appearance", "вигляд дизайн стиль тема скло бенто cash класичний темна світла design style theme look", P),
        row("Акцентний колір", "appearance", LOOK, "колір кольори accent color", P),
        row("Акцентний колір", "appearance", VIEW, "колір кольори accent color", D),
        row("Картка за нахилом", "appearance", LOOK, "нахил гіроскоп tilt", P),
        row("Кольори зі шпалер", "appearance", LOOK, "material you шпалери wallpaper", P),
        row("Сніг", "appearance", LOOK, "снігопад зима snow winter", P),
        row("Сніг", "appearance", VIEW, "снігопад зима snow winter", D),
        row("Зимова іконка", "appearance", LOOK, "новорічна святкова іконка winter icon", P),
        row("Зимова іконка", "appearance", VIEW, "новорічна святкова іконка winter icon", D),
        row("Дизайн", "appearance", VIEW, "вигляд стиль оформлення скло бенто cash класичний design style", D),
        row("Тема", "appearance", LOOK, "темна світла ніч dark light theme", P),
        row("Тема", "appearance", VIEW, "темна світла ніч dark light theme", D),
        row("Файли застосунку", "app", SET, "папка дані folder files", D),
        tool("Вигляд картки", "cards", "скін шкін фон фото гіф гривня картинка колір картки skin card gif image", hint = "Картки"),
    )

    val phone: List<SearchItem> = rows.filter { it.on and P != 0 }.map { it.item }
    val pc: List<SearchItem> = rows.filter { it.on and D != 0 }.map { it.item }
}
