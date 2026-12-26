package ru.local.lentacashback;

import java.util.Locale;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Collections;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

final class ProductMatcher {
    private ProductMatcher() {}

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Map<String, Pattern> RULES = new ConcurrentHashMap<>();
    private static final Map<String, String> NORMALIZED = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(256, .75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, String> entry) {
                    return size() > 4096;
                }
            });

    private static boolean starts(String text, String expression) {
        String unicodeBoundary = "(?=$|[^\\p{L}\\p{N}_])";
        Pattern rule = RULES.computeIfAbsent(expression, key -> Pattern.compile(
                key.replace("\\b", unicodeBoundary), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
        return rule.matcher(text).find();
    }

    // Deliberately conservative: ambiguous products stay unclassified rather than
    // increasing a cashback estimate for a category that may not include them.
    public static boolean matches(String category, String product) {
        String c = normalize(category);
        String p = receiptName(product);
        if (c.contains("подписк")) return false;
        if (c.equals("мед, варенье, джемы")) return starts(p,"^(Мед |Варенье|Джем|Повидло)");
        if (c.equals("готовая кулинария")) return starts(p,"^(Салат готовый|Блюдо готовое|Готовое блюдо|Кулинария)");
        if (c.equals("белые вина")) return starts(p,"^Вино ") && starts(p,"белое|белый") && !starts(p,"игрист|безалкогольн");
        if (c.equals("слабосоленая и копченая рыба")) return starts(p,"^(Рыба|Форель|Семга|Лосось|Сельдь|Скумбрия|Кета|Горбуша|Палтус|Нерка|Голец|Кижуч)") && starts(p,"слабосолен|копчен");
        if (c.equals("шоколадные конфеты")) return starts(p,"^(Конфеты|Набор конфет)") && starts(p,"шоколад");
        if (c.equals("выпечка из пекарни ашан")) return starts(p,"^(Хлеб |Паве |Булочка|Багет|Круассан|Слойка|Пирожок|Пирог|Пампушка|Батон |Лаваш|Лепешка)") && starts(p,"Ашан") && !starts(p,"Красная птица");
        if (c.equals("колбаса и ветчина")) return starts(p,"^(Колбаса|Ветчина)");
        if (c.equals("кофе, цикорий, какао")) return starts(p,"^(Кофе|Цикорий|Какао|Напиток кофейный)");
        if (c.equals("соленья и квашеная капуста")) return starts(p,"^(Огурцы|Томаты|Помидоры|Капуста)") && starts(p,"солен|маринован|квашен");
        if (c.equals("замороженные ягоды, овощи и грибы")) return starts(p,"заморож") && starts(p,"^(Смесь овощ|Смесь ягод|Овощ|Ягод|Брокколи|Капуста|Фасоль|Клубника|Малина|Вишня|Черника|Смородина|Грибы|Шампиньоны|Опенки)");
        if (c.equals("шампанское и игристые вина")) return starts(p,"^(Шампанское|Вино игристое|Игристое вино)") && !starts(p,"безалкогольн");
        if (c.equals("морепродукты")) return starts(p,"^(Креветки|Мидии|Кальмар|Осьминог|Морской коктейль|Коктейль из морепродуктов|Гребешки)");
        if (c.equals("зубные пасты и зубные щетки")) return starts(p,"^(Паста зубная|Зубная паста|Щетка зубная|Зубная щетка)");
        if (c.equals("средства для стирки")) return (starts(p,"^(Порошок|Гель|Капсулы|Средство|Стиральный порошок|Мыло)") && starts(p,"стирк|стиральн")) || starts(p,"^(Кондиционер для белья|Ополаскиватель для белья)");
        if (c.contains("мистраль")) return starts(p,"мистраль|mistral") && starts(p,"^(крупа|гречка|рис |каша|хлопья|завтрак|горох|фасоль|чечевица)");
        if (c.equals("сыр мягкий, плавленый, творожный")) return starts(p,"^сыр ") && starts(p,"мягк|плавлен|творожн|фета|моцарел|рикотт|маскарпон|камамбер|адыгей");
        if (c.equals("вода с газом")) return starts(p,"^вода ") && starts(p,"газирован|с газом") && !starts(p,"негазирован|без газа");
        if (c.equals("энергетические напитки")) return starts(p,"^напиток ") && starts(p,"энергетич");
        if (c.equals("шоколад и шоколадные батончики")) return starts(p,"^шоколад|^батончик.*шоколад");
        if (c.equals("соленья")) return starts(p,"^(огурцы|томаты|помидоры|капуста)") && starts(p,"солен|маринован|квашен");
        if (c.contains("salton")) return starts(p,"salton") && starts(p,"обув|крем|губка|пропитка|дезодорант");
        if (c.equals("средства для гигиены рта")) return starts(p,"^(паста зубная|зубная паста|щетка зубная|зубная щетка|нить зубная|зубная нить|ополаскиватель.*(рта|полости))");
        if (c.equals("консервы рыбные")) return starts(p,"^(тунец|сайра|сардина|шпроты|горбуша|скумбрия|печень трески|консервы рыбные)") && starts(p,"консерв|в масле|в собственном соку|в томат|шпроты|печень трески");
        if (c.equals("творог")) return starts(p,"^творог\\b");
        if (c.equals("кофе зерновой и растворимый")) return starts(p,"^кофе ") && starts(p,"зерн|растворим|сублимирован") && !starts(p,"напиток|молотый");
        if (c.equals("замороженные овощи и ягоды")) return starts(p,"заморож") && starts(p,"^(смесь овощ|смесь ягод|овощ|ягод|брокколи|капуста|фасоль|клубника|малина|вишня|черника|смородина)");
        if (c.equals("виноград")) return starts(p,"^виноград ");
        if (c.equals("кисель, желе, пудинг")) return starts(p,"^(кисель|желе|пудинг)");
        if (c.equals("сосиски")) return starts(p,"^сосиски ");
        if (c.equals("туалетная бумага и бумажные полотенца")) return starts(p,"^(бумага туалетная|туалетная бумага|полотенца бумажные|бумажные полотенца)");
        if (c.contains("almette")) return starts(p, "сыр.*almette");
        if (c.contains("fit kit")) return starts(p, "fit\\s*kit");
        if (c.contains("коломенск")) return starts(p, "вафл.*коломенск");
        if (c.contains("whiskas")) return starts(p, "(корм.*whiskas|whiskas.*корм)");
        if (c.contains("felix")) return starts(p, "(корм.*felix|felix.*корм)") && !starts(p, "влажн");
        if (c.contains("elseve")) return starts(p, "elseve|эльсев");
        if (c.contains("сьесс") || c.contains("syoss")) return starts(p, "syoss|сьесс|сьес");
        if (c.contains("лоск")) return starts(p, "(лоск|losk)") && starts(p, "стирк|порошок|капсул|гель");
        if (c.contains("рутис")) return starts(p, "рутис|rutis");
        if (c.contains("краски loreal")) return starts(p, "(краска|окрашиван).*l.?oreal");
        if (c.contains("pampers")) return starts(p, "pampers");
        if (c.contains("дядя ваня")) return starts(p, "дядя ваня");
        if (c.contains("chesters")) return starts(p, "chesters");
        if (c.contains("витамины t.a.b")) return starts(p, "витамин.*t\\.?a\\.?b");
        if (c.contains("уход за волосами")) return starts(p, "шампун|бальзам.*волос|маск.*волос|кондиционер.*волос|лак.*волос|пенк.*волос");
        if (c.contains("уход за лицом")) return starts(p, "(крем|маска|сыворотка|тоник|пенка|гель).*лиц|мицелляр");
        if (c.contains("для уборки")) return starts(p, "(средство|гель|спрей|порошок).*(чист|уборк|мытья|унитаз|посуд)|чистящ|моющ|губк.*посуд");
        if (c.contains("детские подгузники")) return starts(p, "подгузник|трусики.*дет");
        if (c.contains("детской гигиены")) return starts(p, "(мыло|шампунь|салфетк|крем).*детск");
        if (c.contains("каши и пюре для детей")) return starts(p, "(каша|пюре).*(детск|месяц|фрутонян|агуша|гербер)");
        if (c.equals("мюсли")) return starts(p, "мюсли");
        if (c.contains("мороженое")) return starts(p, "морожен|пломбир|эскимо|сорбет");
        if (c.equals("вода")) return starts(p, "^вода ");
        if (c.equals("томаты свежие")) return starts(p, "^(Томаты|Помидоры)\\b") && starts(p, "свеж") && !starts(p, "консерв|маринован|солен|вялен|сушен|заморож|паста|соус|сок");
        if (c.equals("пирожки, выпечка и бисквиты") && p.startsWith("из пекарни:")) p = p.substring("из пекарни:".length()).trim();
        if (c.contains("пирожки") || c.contains("выпечка и бисквиты")) return starts(p, "^пирож|^булоч|^булка|^круассан|^слойка|^бисквит|^кекс|^ватрушка|^рулет.*бисквит") || (c.equals("пирожки, выпечка и бисквиты") && starts(p, "^пончик"));
        if (c.equals("жевательная резинка")) return starts(p, "жевательн.*резин|^резинка.*жевательн");
        if (c.contains("тихие красные вина")) return starts(p, "^вино.*красн") && !starts(p, "игрист|шампан");
        if (c.contains("сгущенное молоко")) return starts(p, "сгущенн|сгущенк");
        if (c.equals("ряженка")) return starts(p, "ряженк");
        if (c.equals("йогурты")) return starts(p, "^йогурт\\b");
        if (c.equals("йогурты и десерты")) return starts(p, "^йогурт\\b") || (starts(p, "десерт") && starts(p, "кисломолоч|фрукт"));
        if (c.equals("кисломолочка")) return starts(p, "^(кефир|творог|сметана|ряженка|айран|тан)\\b");
        if (c.equals("свежая выпечка")) return starts(p, "^(пирожок|пирожки|пончик|слойка|булк|булоч|пирог|кулич|пицц)|^хлеб.*(ржано.пшенич|пшенич|диетич)");
        if (c.contains("молочные коктейли") || c.contains("молочные десерты")) return starts(p, "(коктейль|десерт|пудинг).*молоч|молоч.*(коктейль|десерт)");
        if (c.contains("сезонные ягоды") || c.contains("экзотические фрукты")) return starts(p, "^(клубник|малин|черник|голубик|ежевик|смородин|крыжовник|банан|ананас|манго|киви|папайя|питахайя|маракуйя)");
        if (c.equals("картофельные чипсы")) return starts(p, "^чипсы") && starts(p, "картоф");
        if (c.contains("чипсы") || c.contains("снеки")) return starts(p, "^(чипсы|сухарики|снеки|снэки|попкорн|начос)");
        if (c.contains("сладкая газированная вода")) return starts(p, "лимонад|напиток.*газирован|^coca.cola|^pepsi|^fanta|^sprite|^добрый.*кола") && !starts(p, "минеральн");
        if (c.contains("твердое мыло")) return starts(p, "^мыло") && !starts(p, "жидк");
        if (c.contains("violette")) return starts(p, "^Сыр творожный.*Violette");
        if (c.contains("mymuse")) return starts(p, "^(Шампунь|Бальзам|Маска|Кондиционер|Средство).*MYMUSE");
        if (c.contains("marco panatti")) return starts(p, "^Кетчуп.*MARCO PANATTI");
        if (c.contains("монбри") || c.contains("белебеевск")) return starts(p, "^Сыр .*?(Монбри|Белебеевск)");
        if (c.contains("belster") || c.contains("santa rosa")) return starts(p, "^Сыр .*?(BELSTER|SANTA ROSA)");
        if (c.contains("supreme") || c.contains("grand plaisir")) return starts(p, "^Сыр .*?(SUPREME|GRAND PLAISIR)");
        if (c.contains("творожные массы")) return starts(p, "^(Масса творожная|Творожная масса|Сырок творожный)");
        if (c.equals("молоко")) return starts(p, "^молоко\\b") && !starts(p, "сгущен|сухое|кокосов|миндальн|овсян|соев|для тела");
        if (c.equals("сметана")) return starts(p, "^сметана\\b");
        if (c.equals("кефир")) return starts(p, "^кефир\\b");
        if (c.equals("сливки")) return starts(p, "^сливки\\b");
        if (c.equals("молочные продукты")) return starts(p, "^(молоко|кефир|сметана|творог|йогурт|ряженка|сливки)\\b") && !starts(p,"кокосов|миндальн|овсян|соев|для тела");
        if (c.contains("кисломолочные напитки")) return starts(p, "^(Кефир|Йогурт питьевой|Айран|Ряженка|Снежок|Тан )");
        if (c.contains("сыры твердые") || c.contains("твердые сыры")) return starts(p, "^Сыр ") && !starts(p, "творожн|плавлен|мягк|рассольн|брынз|фета|моцарел|рикотт|маскарпон|камамбер|адыгей");
        if (c.equals("фрукты")) return starts(p, "^(Яблок|Груш|Банан|Апельсин|Мандарин|Лимон|Грейпфрут|Помело|Киви|Манго|Ананас|Персик|Нектарин|Абрикос|Слив|Хурма|Гранат|Виноград)");
        if (c.contains("зефир") || c.contains("пастила")) return starts(p, "^(Зефир|Пастила)");
        if (c.contains("соки") || c.contains("нектары") || c.contains("морсы")) return starts(p, "^(Сок |Нектар|Морс)") || (c.contains("холодный чай") && starts(p, "чай.*холодн|напиток.*чай"));
        if (c.equals("лимонады")) return starts(p, "^(Лимонад|Напиток газированный)");
        if (c.contains("крупы") || c.contains("бобовые")) return starts(p, "^(Крупа|Гречка|Рис |Горох|Фасоль|Чечевица)");
        if (c.contains("свежие яблоки")) return starts(p, "^Яблок");
        if (c.contains("влажный корм")) return starts(p, "^(Корм .*влажный|Влажный корм)");
        if (c.equals("хлебцы")) return starts(p, "^Хлебцы");
        if (c.contains("глазированные сырки")) return starts(p, "^(Сырок глазированный|Сырок творожный глазированный)");
        if (c.contains("чёрный чай") || c.contains("черный чай")) return starts(p, "^Чай .*черн");
        if (c.contains("цитрусовые")) return starts(p, "^(Апельсин|Мандарин|Лимон|Грейпфрут|Помело)");
        if (c.contains("свежие огурцы")) return starts(p, "^Огурц");
        if (c.contains("lenor")) return starts(p, "^(Кондиционер|Ополаскиватель).*LENOR");
        if (c.contains("персил") || c.contains("persil")) return starts(p, "(персил|persil)") && starts(p, "стирк|порошок|капсул|гель");
        if (c.contains("ariel")) return starts(p, "^(Гель|Порошок|Капсулы).*ARIEL");
        if (c.contains("сметана") && c.contains("творог")) return starts(p, "^(Сметана|Творог|Продукт творожный|Десерт творожный)\\b");
        if (c.contains("красота") || c.contains("гигиена")) return starts(p, "^(Шампунь|Гель-шампунь|Бальзам для губ|Крем-уход|Дезодорант|Зубная|Диски ватные|Палочки ватные|Прокладки|Жидкое .*мыло|Спрей солнцезащитный)\\b");
        if (c.equals("сыры")) return starts(p, "^Сыр ");
        if (c.contains("кефир") && c.contains("йогурт")) return starts(p, "^(Кефир|Йогурт|Айран|Ряженка)\\b");
        if (c.equals("сладости")) return starts(p, "^(Печенье|Карамель|Конфеты|Шоколад|Пастила|Зефир|Драже|Пирожное|Изделие мучное кондитерское|Мармелад|Жевательная резинка)\\b");
        if (c.equals("колбасы")) return starts(p, "^(Колбаса|Сосиски|Сардельки|Ветчина)\\b");
        if (c.equals("яйцо")) return starts(p, "^Яйцо\\b");
        if (c.contains("молоко") && c.contains("сливки")) return starts(p, "^(Молоко|Сливки)\\b") && !starts(p, "сгущен|сухое|кокосов|миндальн|овсян|соев|для тела");
        if (c.contains("масло сливочное")) return starts(p, "^Масло сливочное\\b");
        if (c.contains("бытовая химия")) return starts(p, "^(Стиральный порошок|Средство для стирки|Гель для стирки|Средство чистящее|Пена для очищения обуви)\\b");
        if (c.contains("снэки")) return starts(p, "^(Батончик|Чипсы|Сухарики|Семечки|Орехи|Сырные шарики|Семена чиа|Тараллини|Ядра подсолнечника|Хлебцы)\\b");
        if (c.contains("хлеб") && c.contains("выпечка")) return starts(p, "^(Хлеб |Булочка|Булка|Круассан|Слойка|Лаваш|Батон |Лепешка|Гата)\\b");
        if (c.contains("вода") && c.contains("напитки")) return starts(p, "^(Вода питьевая|Сок |Напиток [^к]|Лимонад)\\b");
        if (c.equals("крупы")) return starts(p, "^(Каша |Хлопья|Крупа|Гречка|Рис )\\b");
        if (c.equals("макароны")) return starts(p, "^(Макароны|Лапша)\\b");
        if (c.equals("рыба и морепродукты")) return starts(p, "^(Креветки|Сельдь|Рыба|Форель|Лосось)\\b");
        if (c.equals("птица")) return starts(p, "^(Курица|Индейка|Филе куриное)\\b");
        if (c.equals("мясо")) return starts(p, "^(Говядина|Свинина|Мясо|Фарш)\\b");
        if (c.equals("соусы")) return starts(p, "^(Майонез|Кетчуп|Соус)\\b");
        if (c.equals("консервы")) return starts(p, "^(Тунец .*в собственном соку|Кукуруза .*консервированная|Горошек .*консервированный)\\b");
        if (c.equals("вино")) return starts(p, "^Вино ");
        if (c.equals("кофе, какао")) return starts(p, "^(Кофе|Какао|Напиток кофейный)\\b");
        if (c.equals("чай")) return starts(p, "^Чай ");
        return false;
    }

    // Only move known leading brands, keeping them available for branded offers.
    private static final Pattern BRAND = Pattern.compile(
            "^[«\"]?(домик в деревне|простоквашино|вкуснотеево|село зеленое|экомилк|савушкин|эпика|epica|активиа|чудо|данон|danone|красная цена|моя цена|пестравка)[»\"]?[ ,:–-]+(?=(?:молоко|сметана|кефир|творог|йогурт|сливки|сыр|масло|ряженка|смет|твор|йог|кеф|мол)(?:$|[^\\p{L}]))");
    private static final Pattern SHORT = Pattern.compile("^(смет|твор|кеф|йог|мол)(?:\\.\\s*|\\s+)(?=\\S)");
    static String receiptName(String value) {
        String name = normalize(value);
        java.util.regex.Matcher brand = BRAND.matcher(name);
        if (brand.find()) name = name.substring(brand.end()) + " " + brand.group(1);
        java.util.regex.Matcher shortName = SHORT.matcher(name);
        if (!shortName.find()) return name;
        String rest = name.substring(shortName.end());
        switch (shortName.group(1)) {
            case "смет": return "сметана " + rest;
            case "кеф": return "кефир " + rest;
            case "йог": return "йогурт " + rest;
            case "твор": return starts(rest, "^\\d+(?:[.,]\\d+)?\\s*%") ? "творог " + rest : name;
            case "мол": return starts(rest, "^(?:\\d+(?:[.,]\\d+)?\\s*%|пастериз|ультрапастериз)") ? "молоко " + rest : name;
            default: return name;
        }
    }

    static String normalize(String value) {
        if (value == null) return "";
        String cached = NORMALIZED.get(value);
        if (cached != null) return cached;
        String result = WHITESPACE.matcher(value.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replace('\u00a0', ' ').replace('\u202f', ' ')).replaceAll(" ").trim();
        NORMALIZED.put(value, result);
        return result;
    }

}
