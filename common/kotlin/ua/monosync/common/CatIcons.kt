package ua.monosync.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.Image
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A pod with vapour over its mouthpiece. */
private val Vape: ImageVector by lazy {
    val ink = SolidColor(Color.Black)
    fun path(d: String) = PathParser().parsePathString(d).toNodes()
    ImageVector.Builder("Vape", 24.dp, 24.dp, 24f, 24f)
        .addPath(path("M7.4,10.6 h4.2 a1.4,1.4 0 0,1 1.4,1.4 v8.6 a1.4,1.4 0 0,1 -1.4,1.4 h-4.2 a1.4,1.4 0 0,1 -1.4,-1.4 v-8.6 a1.4,1.4 0 0,1 1.4,-1.4 z M8.6,13.2 v3.2 h1.8 v-3.2 z"), PathFillType.EvenOdd, fill = ink)
        .addPath(path("M8.2,6.6 h2.6 l0.9,3 h-4.4 z"), fill = ink)
        .addPath(path("M10.6,5 C10.8,3 13.4,4 13.6,1.8 M13.6,7.4 C13.8,4.8 17.2,6 17.4,3.2"), stroke = ink, strokeLineWidth = 1.6f, strokeLineCap = StrokeCap.Round)
        .build()
}

/** [words] are the beginnings of words that call for this icon; with a dot, the whole word. */
class CatIcon(val id: String, val title: String, val image: ImageVector, words: String = "") {
    private val words = words.split(' ').filter { it.isNotEmpty() }

    internal fun fits(part: String) = words.maxOfOrNull { w -> if (if (w.endsWith('.')) part + '.' == w else part.startsWith(w)) w.length else 0 } ?: 0
}

object CatIcons {
    val sections: List<Pair<String, List<CatIcon>>> = with(Icons.Rounded) {
        listOf(
            "Їжа й напої" to listOf(
                CatIcon("groceries", "Продукти", LocalGroceryStore, "продукт супермаркет grocer"),
                CatIcon("cafe", "Кафе", LocalCafe, "кава кави каву кав'ярн coffee чай"),
                CatIcon("restaurant", "Ресторан", Restaurant, "ресторан їжа обід вечер restaurant food"),
                CatIcon("fastfood", "Фастфуд", Fastfood, "фаст бургер fast burger шаурм"),
                CatIcon("pizza", "Піца", LocalPizza, "піц pizza"),
                CatIcon("ramen", "Суші й рамен", RamenDining, "суші рамен азі sushi ramen"),
                CatIcon("bakery", "Випічка", BakeryDining, "випічк хліб пекар bak"),
                CatIcon("cake", "Солодощі", Cake, "солод торт десерт цукерк sweet cake"),
                CatIcon("icecream", "Морозиво", Icecream, "мороз ice."),
                CatIcon("delivery", "Доставка їжі", DeliveryDining, "доставк glovo bolt deliver"),
                CatIcon("water", "Вода", WaterDrop, "вода воду water"),
                CatIcon("egg", "Сніданок", EggAlt, "сніда breakfast"),
            ),
            "Цигарки й алкоголь" to listOf(
                CatIcon("smoking", "Сигарети", SmokingRooms, "сигарет цигар тютюн куріння стік стіки iqos glo. cigar tobacco smok"),
                CatIcon("vape", "Вейпи", Vape, "вейп vape електронк рідин под. поди pod."),
                CatIcon("nosmoking", "Кидаю курити", SmokeFree),
                CatIcon("beer", "Пиво", SportsBar, "пив beer паб."),
                CatIcon("wine", "Вино", WineBar, "вино вина wine"),
                CatIcon("liquor", "Алкоголь", Liquor, "алкогол алко горілк віск alco liquor"),
                CatIcon("cocktail", "Бар", LocalBar, "бар. бари коктейл bar."),
                CatIcon("club", "Нічне життя", Nightlife, "клуб тус вечірк party club"),
            ),
            "Транспорт і поїздки" to listOf(
                CatIcon("transport", "Транспорт", DirectionsBus, "транспорт автобус маршрутк проїзд bus."),
                CatIcon("taxi", "Таксі", LocalTaxi, "таксі uber taxi"),
                CatIcon("car", "Авто", DirectionsCar, "авто машин car."),
                CatIcon("fuel", "Пальне", LocalGasStation, "пальн бензин азс. fuel gas."),
                CatIcon("repair", "Ремонт авто", CarRepair, "сто. шиномонтаж"),
                CatIcon("parking", "Парковка", LocalParking, "парков park"),
                CatIcon("train", "Потяг", Train, "потяг залізниц train"),
                CatIcon("metro", "Метро", Subway, "метро subway"),
                CatIcon("bike", "Велосипед", PedalBike, "вело bike"),
                CatIcon("scooter", "Самокат", ElectricScooter, "самокат scooter"),
                CatIcon("moto", "Мотоцикл", TwoWheeler, "мото скутер moto"),
                CatIcon("travel", "Подорожі", Flight, "подорож літак відпустк квитк travel trip"),
                CatIcon("hotel", "Готель", Hotel, "готел hotel booking"),
                CatIcon("beach", "Море", BeachAccess, "море пляж beach sea."),
                CatIcon("camping", "Природа", Forest, "похід природ кемпінг camp"),
                CatIcon("luggage", "Багаж", Luggage, "багаж валіз"),
            ),
            "Дім і рахунки" to listOf(
                CatIcon("home", "Дім", Home, "дім дому дома будин home"),
                CatIcon("rent", "Оренда", VpnKey, "оренд квартир rent"),
                CatIcon("utilities", "Комунальні", Lightbulb, "комунал світло utilit"),
                CatIcon("energy", "Електрика", Bolt, "електрик електроен генератор power"),
                CatIcon("internet", "Інтернет", Wifi, "інтернет internet wifi"),
                CatIcon("furniture", "Меблі", Chair, "мебл диван furniture"),
                CatIcon("tools", "Ремонт", Handyman, "ремонт інструмент буд repair tool"),
                CatIcon("cleaning", "Прибирання", CleaningServices, "прибиран побут хімія clean"),
                CatIcon("laundry", "Прання", LocalLaundryService, "пранн хімчист laundry"),
                CatIcon("garden", "Сад і квіти", Yard, "сад. город рослин garden"),
                CatIcon("bills", "Рахунки", Receipt, "рахун платеж bill"),
                CatIcon("security", "Охорона", Security, "охорон"),
            ),
            "Здоров'я й краса" to listOf(
                CatIcon("health", "Здоров'я", LocalHospital, "здоров лікар медиц health doctor"),
                CatIcon("pharmacy", "Ліки", Medication, "ліки аптек pharm"),
                CatIcon("dentist", "Аналізи", Biotech, "аналіз лаборатор"),
                CatIcon("mind", "Психолог", Psychology, "психол терап therap"),
                CatIcon("sport", "Спортзал", FitnessCenter, "спорт зал. тренуван фітнес gym fitness sport"),
                CatIcon("yoga", "Йога", SelfImprovement, "йог yoga"),
                CatIcon("beauty", "Краса", Face, "крас космет beauty"),
                CatIcon("haircut", "Стрижка", ContentCut, "стриж перукар барбер hair barber"),
                CatIcon("spa", "Спа", Spa, "спа. масаж манік spa."),
            ),
            "Покупки" to listOf(
                CatIcon("clothes", "Одяг", Checkroom, "одяг взутт кросівк cloth shoe"),
                CatIcon("bag", "Покупки", ShoppingBag, "покупк шопінг shop"),
                CatIcon("electronics", "Техніка", Devices, "технік електронік ноут комп electron"),
                CatIcon("headphones", "Навушники", Headphones, "навушник"),
                CatIcon("watch", "Годинник", Watch, "годинник watch"),
                CatIcon("jewelry", "Прикраси", Diamond, "прикрас ювелір jewel"),
                CatIcon("gifts", "Подарунки", Redeem, "подарун gift"),
                CatIcon("flowers", "Квіти", LocalFlorist, "квіти квіт flower"),
                CatIcon("parcel", "Посилки", LocalShipping, "посил пошт parcel post"),
                CatIcon("online", "Онлайн-магазини", ShoppingCart, "онлайн розетк маркетплейс online"),
            ),
            "Розваги" to listOf(
                CatIcon("fun", "Ігри", SportsEsports, "ігри ігор steam розваг game"),
                CatIcon("digital", "Підписки", Subscriptions, "підписк subscription"),
                CatIcon("movie", "Кіно", LocalMovies, "кіно фільм театр movie cinema"),
                CatIcon("music", "Музика", MusicNote, "музик концерт music"),
                CatIcon("books", "Книги", MenuBook, "книг книж book"),
                CatIcon("hobby", "Хобі", Palette, "хобі малюван hobby art."),
                CatIcon("photo", "Фото", PhotoCamera, "фото photo"),
                CatIcon("bets", "Ставки", Casino, "ставк казино лотере bet. casino"),
                CatIcon("football", "Футбол", SportsSoccer, "футбол football"),
                CatIcon("fishing", "Рибалка", Phishing, "рибал риболов fishing"),
                CatIcon("party", "Свята", Celebration, "свят народжен holiday"),
                CatIcon("ticket", "Квитки на події", ConfirmationNumber, "поді event"),
            ),
            "Сім'я й справи" to listOf(
                CatIcon("kids", "Діти", ChildCare, "діт дит малюк kid child baby"),
                CatIcon("toys", "Іграшки", Toys, "іграшк toy"),
                CatIcon("family", "Сім'я", FamilyRestroom, "сім батьк мам родин family"),
                CatIcon("love", "Кохання", Favorite, "кохан побачен дівчин хлоп love date"),
                CatIcon("friends", "Друзі", Groups, "друз friend"),
                CatIcon("pets", "Тварини", Pets, "тварин кіт. кота коти собак пес. pet cat. dog"),
                CatIcon("education", "Навчання", School, "навчан курс школ універ educat course"),
                CatIcon("work", "Робота", Work, "робот бізнес work business"),
                CatIcon("mobile", "Зв'язок", Smartphone, "зв'язок мобіл телефон mobile phone"),
                CatIcon("app", "Програми", Code, "програм хостинг сервер software"),
                CatIcon("ai", "ШІ", AutoAwesome, "ші. ai. chatgpt"),
            ),
            "Гроші" to listOf(
                CatIcon("cash", "Готівка", LocalAtm, "готівк cash"),
                CatIcon("transfers", "Перекази", SwapHoriz, "переказ transfer"),
                CatIcon("savings", "Заощадження", Savings, "заощад відклад saving"),
                CatIcon("invest", "Інвестиції", TrendingUp, "інвест акці invest stock"),
                CatIcon("crypto", "Крипта", CurrencyBitcoin, "крипт біткоїн crypto bitcoin"),
                CatIcon("loan", "Кредит", CreditCard, "кредит позик борг loan debt credit"),
                CatIcon("bank", "Банк", AccountBalance, "банк коміс bank fee."),
                CatIcon("tax", "Податки", RequestQuote, "податк фоп. tax"),
                CatIcon("fine", "Штрафи", Gavel, "штраф юрист fine"),
                CatIcon("insurance", "Страхування", HealthAndSafety, "страх insur"),
                CatIcon("donate", "Донати", VolunteerActivism, "донат зсу. благод збір donat charit"),
                CatIcon("army", "Військо", MilitaryTech, "військ арм тактич army"),
                CatIcon("other", "Інше", Category),
            ),
        )
    }
    val all = sections.flatMap { it.second }
    private val byId = all.associateBy { it.id }

    fun byId(id: String?): CatIcon? = byId[id]

    /** The icon a name asks for. */
    fun guess(name: String): CatIcon? {
        val parts = name.lowercase().replace('’', '\'').split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() }
        return parts.firstNotNullOfOrNull { p -> all.maxByOrNull { it.fits(p) }?.takeIf { it.fits(p) > 0 } }
    }

    /** The chosen icon, else the one of the built-in group, else a guess by the name. */
    fun of(icon: String?, group: String?, name: String): CatIcon? = byId(icon) ?: byId(group) ?: guess(name)
}

@Composable
fun CatIconGrid(picked: String?, look: PickerInk, accent: Color, onAccent: Color, modifier: Modifier = Modifier, onPick: (String) -> Unit) {
    val state = rememberLazyGridState()
    LaunchedEffect(Unit) {
        var at = 0
        CatIcons.sections.forEach { (_, list) ->
            if (list.any { it.id == picked }) { state.scrollToItem(at); return@LaunchedEffect }
            at += list.size + 1
        }
    }
    LazyVerticalGrid(GridCells.Adaptive(46.dp), modifier, state, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CatIcons.sections.forEach { (title, list) ->
            item(title, span = { GridItemSpan(maxLineSpan) }) { BasicText(look.tr(title), Modifier.padding(top = 6.dp), style = look.text.copy(color = look.sub, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)) }
            items(list, { it.id }) { i ->
                val on = i.id == picked
                val name = look.tr(i.title)
                Box(
                    Modifier.aspectRatio(1f).clip(RoundedCornerShape(15.dp)).background(if (on) accent else look.soft)
                        .selectable(on, role = Role.RadioButton) { onPick(i.id) }.semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) { Image(rememberVectorPainter(i.image), null, Modifier.fillMaxSize().padding(11.dp), colorFilter = ColorFilter.tint(if (on) onAccent else look.ink)) }
            }
        }
    }
}
