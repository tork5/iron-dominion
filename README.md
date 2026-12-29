<img src="src/main/resources/assets/iron_dominion/icon.png" width="92" align="right" alt="Iron Dominion">

# Iron Dominion · Железная держава

**Minecraft Java 26.4 · Fabric · кооперативная стратегия от [TorK](https://github.com/tork5)**

Шесть поселенцев, чертёж ратуши и деревянный топор. Вы назначаете строителя, подвозите первые материалы и решаете, куда вести город. Можно разделить работу с друзьями, наладить доставку из шахты, поставить лучников на стенах и встретить первый налёт.

**[Скачать 0.9.0](https://github.com/tork5/iron-dominion/releases/tag/v0.9.0)** · [Руководство игрока](docs/PLAYER-RU.txt) · [Нужна помощь](ROADMAP.md) · [Сообщить о доработке](https://github.com/tork5/iron-dominion/issues/new?template=development.yml) · [English](#english)

## Где остановилась разработка

В `main` находится **0.10.0-dev**. Над ратушей, домами, общественными зданиями и совместимостью старых чертежей уже проделана часть работы. Следующий шаг — [закончить оформление производственных зданий, хозяйств и укреплений](ROADMAP.md).

Для обычной игры скачайте **[0.9.0](https://github.com/tork5/iron-dominion/releases/tag/v0.9.0)**. Версия разработки обновляет формат данных города до 10. Проверяйте её на отдельной копии мира. Для отката восстановите резервную копию.

## Как играть

1. Создайте профиль **Minecraft 26.4** с [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1 и Java 25. Перед обновлением сделайте копию мира.
2. Закройте игру. Положите в `mods` [Iron Dominion 0.9.0](https://github.com/tork5/iron-dominion/releases/download/v0.9.0/iron-dominion-fabric-0.9.0%2Bmc26.4.jar) и [Fabric API 0.169.4+26.4](https://modrinth.com/mod/fabric-api/version/7GNp109z). У всех участников должны совпадать версии.
3. Откройте мир и нажмите **B**. Выберите имя, цвет и стиль города. Найдите место 11×11 для ратуши. Стрелки сдвигают план, **Num + / −** меняют высоту, **R** поворачивает, **J** открывает координаты. Подтвердите место клавишей **B**.
4. В разделе «Жители» назначьте строителя. Дайте ему деревянный топор через **Shift + ПКМ**. Откройте «Постройки → Ратуша → Смета» и передайте материалы. Для первой стройки хижина строителя не нужна. Поставьте её следующей.

**По локальной сети** хозяин открывает «Esc → Кооп · Wi-Fi → Открыть для друзей». Гость выбирает «Сетевая игра → Кооп · Wi-Fi → Войти в мир». После основания города отправьте приглашение через «Держава → Совет».

| Что можно добавить | Для чего |
| --- | --- |
| [Just Enough Items 32.5.0.16](https://modrinth.com/mod/jei/version/iw2WQJ66) | Найти чертежи, материалы по уровням и рецепты снаряжения |
| [Dominion Stacks](addons/dominion-stacks/README.md) | Отдельный мод на стаки до 1 000 предметов. Ставьте всем игрокам и на сервер. Перед удалением разделите большие стаки или вернитесь к резервной копии |

## Что есть в моде

- **Строительство.** 36 городских типов зданий, три формы жилья, пять уровней и 12 стилей. Стиль задаёт ратуша. Работники расчищают площадки, а игроки видят общий чертёж и могут помогать.
- **Жители.** Профессии, характеры, инвентари, инструменты и экипировка. Шахтёр ведёт ярусы под зданием, лесоруб высаживает деревья, повар кормит жителей в столовой.
- **Защита.** Выбирайте соперника или волны налётов. Можно оставить мечи и луки или открыть огнестрельное оружие, танки и вертолёты. В мире есть режим управления сверху.

## Продолжить разработку

Для начала подойдут две задачи.

- **Без программирования** — [проверить первую стройку на двух компьютерах](https://github.com/tork5/iron-dominion/issues/1). Запишите, видит ли гость движение чертежа и сохраняются ли материалы после повторного входа.
- **Для разработчика** — [доработать хижину рыбака I–V](https://github.com/tork5/iron-dominion/issues/2). У задачи есть ориентиры по стилю и список проверок.

[Выберите задачу](ROADMAP.md), [создайте форк](https://github.com/tork5/iron-dominion/fork) и соберите его с **JDK 25**. На Windows запустите `.\gradlew.bat build`, на Linux или macOS — `./gradlew build`. В `build/libs` появятся JAR основного мода и дополнения. Файл `-sources.jar` нужен для разработки.

[Как внести изменения](CONTRIBUTING.md) · [Карта кода и проверки](docs/DEVELOPMENT.md) · [Текущие доработки](https://github.com/tork5/iron-dominion/issues?q=is%3Aissue%20is%3Aopen%20label%3Adevelopment) · [Форки](https://github.com/tork5/iron-dominion/forks) · [История веток и форков](https://github.com/tork5/iron-dominion/network)

Если продолжаете мод в своей ветке или под другим именем, [оставьте ссылку и пару слов](https://github.com/tork5/iron-dominion/issues/new?template=development.yml). Так TorK узнает о проекте, а другие участники смогут к вам присоединиться. Это добровольно.

**Автор оригинала — TorK.** Код и собственные ресурсы доступны по [Apache License 2.0](LICENSE). При распространении сохраняйте относящиеся к вашей версии сведения из [NOTICE](NOTICE), прикладывайте лицензию и отмечайте изменения в файлах. Пример подписи есть в [CONTRIBUTING.md](CONTRIBUTING.md).

## English

Iron Dominion is a Russian-language co-op colony strategy mod for Minecraft Java 26.4 by TorK. The main branch contains unfinished 0.10.0-dev work. Use a copy of your world for testing. Start with six settlers, assign workers, supply individual blocks for construction and defend your town. Modern weapons and vehicles are optional.

Install [Fabric Loader](https://fabricmc.net/use/installer/) 0.20.1, [Fabric API](https://modrinth.com/mod/fabric-api/version/7GNp109z) and the [0.9.0 release](https://github.com/tork5/iron-dominion/releases/tag/v0.9.0) with Java 25. Press **B** in a world to start. Assign a builder, hand them a wooden axe and supply the town hall.

Contributions and independent forks are welcome. Try [testing LAN play](https://github.com/tork5/iron-dominion/issues/1) or [improving the fishing hut](https://github.com/tork5/iron-dominion/issues/2). Use JDK 25 and run `./gradlew build` or `.\gradlew.bat build`. Please [share what you are building](https://github.com/tork5/iron-dominion/issues/new?template=development.yml) if you would like the original author to know. [Apache-2.0](LICENSE) · [Original credits](NOTICE) · [Third-party components](THIRD_PARTY.md).

Unofficial Minecraft mod. Not approved by or associated with Mojang or Microsoft.
