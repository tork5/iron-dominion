package dev.tork.dominion;

import java.util.SplittableRandom;
import java.util.HashSet;

final class CitizenNames {
    private CitizenNames() {}
    private static final String[] MEN = ("Алексей Андрей Александр Максим Артём Илья Николай Виталий Сергей " +
            "Михаил Олег Юрий Даниил Иван Глеб Семён Вадим Антон Егор Павел Виктор Руслан Леонид Роман " +
            "Станислав Матвей Дамир Дмитрий Артур Фёдор Константин Владислав Борис Тимофей Денис Кирилл " +
            "Ярослав Марк Герман Арсений Пётр Василий Захар Никита Савелий Валерий Владимир Степан").split(" ");
    private static final String[] WOMEN = ("Александра Мария Юлия Алиса Светлана Дарья Юлиана Ирина Елизавета " +
            "Виктория Екатерина Ксения Яна Анастасия Валерия Анна Елена София Кира Вера Полина Таисия Ольга " +
            "Евгения Варвара Зоя Наталья Ева Ульяна Лилия Алёна Арина Мирослава Нина Диана Алина Галина " +
            "Василиса Надежда Есения Татьяна Вероника Марина Аделина Лидия Амина Мила Людмила").split(" ");
    private static final String[] FAMILIES = ("Соколов Кузнецов Лебедев Орлов Ершов Егоров Жуков " +
            "Ларин Фомин Мельников Новиков Соловьёв Петров Горшков Селезнёв Дорофеев Волков Журавлёв " +
            "Киселёв Власов Быков Сафонов Акимов Крылов Лавров Демидов Воробьёв Панин Морозов " +
            "Фёдоров Макаров Зимин Данилов Давыдов Цветков Гусев Афанасьев Иванов Беляев Сидоров " +
            "Андреев Семёнов Волошин Громов Михайлов Смирнов Захаров Тихонов Карпов Степанов Белов " +
            "Зайцев Гончаров Рябов Ковалёв Филиппов Дроздов Елисеев Исаков Романов Ильин Зорин " +
            "Дубровин Зыков Куприн Котов Савельев Назаров Виноградов Гаврилов Мартынов Пахомов").split(" ");

    private static final String[] RARE_MEN = {
        "Киан Рябов","Райан Гуслин","Леонид Ди Капров","Том Крутов","Арнольд Шварцев",
        "Иван Урганцев","Александр Петровичев","Данила Козловцев","Сергей Бодровцев","Юрий Никулинцев",
        "Максим Мармоков","Дмитрий Куплиновский","Евгений Баженовский","Влад Бумагин",
        "Вячеслав Бустеров","Илья Мэдисонов","Андрей Папичев","Роман Лолошкин","Дмитрий Позовский"
    };
    private static final String[] RARE_WOMEN = {
        "Эмма Каменева","Скарлетт Иоаннова","Наталья Портманова","Маргарита Роббина",
        "Анджелина Жолина","Екатерина Скулова","Ольга Куриленкова","Елена Яковлецкая",
        "Татьяна Дороничева","Екатерина Клэпова","Карина Стримерова","Дарья Корейкова",
        "Анастасия Ивлинская","Алина Лисичкина","Юлия Шпулина"
    };

    static String next(Colony c, int serial) {
        var used = new HashSet<String>();
        for (var p:c.people) used.add(p.name);
        long seed = c.id.getMostSignificantBits() ^ c.id.getLeastSignificantBits();
        var random = new SplittableRandom(seed + serial * 0x9E3779B97F4A7C15L);
        boolean female = (serial & 1) != 0;
        if (random.nextInt(50)==0) {
            var rare = female ? RARE_WOMEN : RARE_MEN;
            String candidate = rare[random.nextInt(rare.length)];
            if (!used.contains(candidate)) return candidate;
        }
        var names = female ? WOMEN : MEN;
        int offset = random.nextInt(names.length * FAMILIES.length);
        for (int i=0;i<names.length * FAMILIES.length;i++) {
            int k = (offset + i) % (names.length * FAMILIES.length);
            String candidate = names[k / FAMILIES.length] + " " + FAMILIES[k % FAMILIES.length]
                    + (female ? "а" : "");
            if(!used.contains(candidate)) return candidate;
        }
        throw new IllegalStateException("Exceeded city population cap");
    }
}
