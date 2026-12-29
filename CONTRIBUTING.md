# Как продолжить Iron Dominion

Можно прислать небольшую правку или развивать свою версию. Если вы ещё выбираете, [посмотрите задачи](ROADMAP.md) и [проверьте, что уже в работе](https://github.com/tork5/iron-dominion/issues?q=is%3Aissue%20is%3Aopen%20label%3Adevelopment).

## Как дать знать автору

[Откройте карточку «Беру задачу»](https://github.com/tork5/iron-dominion/issues/new?template=development.yml). Достаточно одной фразы о доработке. Если форк уже есть, добавьте ссылку. Когда выпустите версию, можно оставить ссылку на неё в той же карточке. Если к задаче уже открыто обсуждение, напишите там.

Это добровольно. Начать можно без одобрения автора. Публикуйте только те ссылки и сведения, которые готовы показать всем.

## Работа с кодом

1. [Создайте форк](https://github.com/tork5/iron-dominion/fork), склонируйте его, откройте ветку `main` и создайте отдельную ветку под одну задачу. Например, `git switch -c improve-fishery`.
2. Установите JDK 25. Запустите `./gradlew build` или `.\gradlew.bat build`. [Руководство](docs/DEVELOPMENT.md) подскажет, где искать нужный класс и какую проверку запускать чаще.
3. Проверьте результат на копии мира. Для сетевых правок опишите, что видят хозяин и гость. Если изменили чертёж, проверьте новую стройку, улучшение, ремонт и загрузку старого заказа.
4. Откройте Pull Request в `tork5/iron-dominion:main`. Напишите, что изменилось и как это повторить. Для отдельного форка отправлять Pull Request не обязательно.

Игровые архивы, миры, персональные настройки, логи и сторонние моды оставьте вне коммита. Предлагайте только код и ресурсы, которые можно распространять на условиях проекта.

## Как отметить оригинал

Оригинальные код, документация и ресурсы распространяются на условиях [Apache License 2.0](LICENSE). В разделе 4 описаны условия распространения. Сохраните относящиеся к вашей версии сведения об авторстве, приложите лицензию, отметьте изменённые файлы и перенесите применимые сведения из [NOTICE](NOTICE). Gradle уже включает оба файла в JAR.

На странице вашей версии можно также указать автора оригинала, например так.

> В основе проекта лежит [Iron Dominion](https://github.com/tork5/iron-dominion) от TorK. В этой версии мы изменили работу шахтёров и добавили новые рудники.

Отдельной версии удобно дать собственное имя. Укажите своих авторов и ссылку на свой трекер, сохранив происхождение проекта. Если ваш мод должен заменять оригинал в старых мирах, учитывайте, что изменение идентификатора `iron_dominion` затронет сохранённые блоки и предметы.

## English

Fork `main`, make one focused change and run `./gradlew build` with JDK 25. Include reproduction steps, tests and save compatibility notes with your pull request. You can also publish your own fork. If you like, [share its link with TorK](https://github.com/tork5/iron-dominion/issues/new?template=development.yml).

Follow [Apache-2.0, section 4](LICENSE) when distributing changes. Keep the applicable [NOTICE](NOTICE) credits and mark changed files. You can also credit the original author on your project page.

> Based on [Iron Dominion by TorK](https://github.com/tork5/iron-dominion). This fork changes…
