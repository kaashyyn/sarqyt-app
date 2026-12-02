package com.sarqyt.ui.screen

import com.sarqyt.model.Category
import com.sarqyt.model.Listing

/** Что это за еда — для плиток «Выпечка», «Сытное», «Десерты» на главной. */
enum class FoodKind { BAKERY, HEARTY, DESSERT }

/**
 * Вид еды позиции — по её названию, а если по названию не понять
 * (у бокса-сюрприза названия нет), — по категории заведения.
 *
 * Раньше плитки смотрели только на категорию заведения: у Luma coffee
 * она «Выпечка», и её «Сендвич с курицей» попадал в «Выпечку», но не в
 * «Сытное»; «Торт-Сникерс» у пекарни не попадал в «Десерты». Позиция
 * может относиться к двум видам сразу: «Круассан с курицей» — и выпечка,
 * и сытное.
 */
fun Listing.foodKinds(): Set<FoodKind> {
    val byTitle = foodKindsOf(title)
    if (byTitle.isNotEmpty()) return byTitle
    return when (category) {
        Category.BAKERY, Category.COFFEE -> setOf(FoodKind.BAKERY)
        Category.DESSERT -> setOf(FoodKind.DESSERT)
        Category.CAFE, Category.FASTFOOD, Category.SUSHI, Category.NATIONAL, Category.PIZZA,
        Category.HEALTHY, Category.VEGAN, Category.GROCERY, Category.MARKET -> setOf(FoodKind.HEARTY)
        Category.ALL, Category.DRINKS -> emptySet()
    }
}

/** Виды еды по словам названия. Пусто — по названию не понять. */
internal fun foodKindsOf(title: String): Set<FoodKind> {
    val words = title.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptySet()
    val kinds = mutableSetOf<FoodKind>()
    for (word in words) {
        if (Exclusions.any { word.startsWith(it) }) continue
        if (DessertStems.any { word.startsWith(it) }) kinds += FoodKind.DESSERT
        else if (BakeryStems.any { word.startsWith(it) }) kinds += FoodKind.BAKERY
        else if (HeartyStems.any { word.startsWith(it) }) kinds += FoodKind.HEARTY
    }
    return kinds
}

// Начала слов. Порядок проверки — десерт, выпечка, сытное: «пирожное»
// начинается как «пирожок», но это десерт.
private val DessertStems = listOf(
    "торт", "пирожн", "чизкейк", "тарт", "эклер", "десерт", "морожен", "пломбир", "тирамису",
    "маффин", "кекс", "капкейк", "брауни", "медовик", "наполеон", "пудинг", "мусс", "суфле",
    "зефир", "пастил", "пончик", "донат", "вафл", "шоколад", "крем", "сникерс", "печень",
    "макарун", "трайфл", "панакот", "профитрол", "безе", "меренг", "чак", "баурсак",
    "cake", "dessert", "cheesecake", "brownie", "muffin", "cookie", "donut", "tart",
)
private val BakeryStems = listOf(
    "круассан", "булоч", "булк", "хлеб", "багет", "батон", "слойк", "слоен", "пирожок", "пирожк",
    "пирог", "самс", "синнабон", "бриош", "бублик", "бейгл", "лепешк", "чиабат", "фокач",
    "ватрушк", "плюшк", "улитк", "штрудел", "рогалик", "кулич", "выпечк", "нан", "тоқаш",
    "croissant", "bread", "bun", "bagel", "baguette", "cinnabon", "pastry",
)
private val HeartyStems = listOf(
    "сэндвич", "сендвич", "бутерброд", "панини", "салат", "суп", "борщ", "солянк", "плов",
    "лагман", "манты", "бешбармак", "пицц", "бургер", "шаурм", "шаверм", "донер", "лаваш",
    "ролл", "суши", "паст", "лапш", "рис", "кур", "говяд", "мяс", "котлет", "пельмен",
    "вареник", "омлет", "каш", "ланч", "обед", "ужин", "гриль", "стейк", "рыб", "лосос",
    "семг", "тунец", "кесадил", "буррито", "хот", "сосиск", "ветчин", "бекон", "фалафел",
    "боул", "поке", "запеканк", "гарнир", "овощ", "ет", "тамақ",
    "sandwich", "salad", "soup", "pizza", "burger", "wrap", "chicken", "beef", "bowl", "lunch",
)
// Слова, которые начинаются как еда другого вида: «тортилья» — не торт,
// «тартар» — не тарт, «супер» — не суп, «кремовый сыр» — не десерт.
// «Пастила» ловится раньше «пасты»: десерты проверяются первыми.
private val Exclusions = listOf("тортиль", "тартар", "супер", "кремов", "рисун", "хотя")
