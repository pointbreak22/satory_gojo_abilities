# TriOrb: серверный плагин для блоков

Ассет-пак `HytaleMod_TriOrb` (в `UserData\Mods`) даёт предмет Infinity Marble и три шара.
Шары Blue и Red двигают только сущности: их взрыв с отдачей блоки не трогает.
Плагин `TriOrbPhysics.jar` добавляет к этому блоки:

- **Blue** (ЛКМ): блоки в шаре вокруг точки попадания срываются и летят к ней.
- **Red** (ПКМ): блоки разлетаются от точки попадания.
- Purple остаётся как был: он стирает блоки взрывом.

Как это работает: система ECS `OrbImpactSystem` ловит удаление снарядов `TriOrb_Blue_TierN`
и `TriOrb_Red_TierN` (снаряд удаляется сразу после попадания). В точке попадания `BlockForce`
повторяет встроенный `FallingBlock.fallBlock`: убирает блок и создаёт сущность падающего блока,
но перед добавлением задаёт ей скорость. Дальше блок летит по встроенной физике
и при касании земли снова встаёт блоком.

| Заряд | Радиус | Наибольшее число блоков | Red: скорость толчка | Blue: скорость = расстояние × |
|---|---|---|---|---|
| Tier0 (<0.5 с) | 3 | 30 | 8 | 2.0 |
| Tier1 | 4 | 60 | 11 | 2.4 |
| Tier2 | 5 | 110 | 14 | 2.8 |
| Tier3 (1.5 с+) | 6 | 180 | 18 | 3.2 |

Числа заданы в начале `plugin/src/com/pointbreak22/triorb/BlockForce.java`.
Не двигаются воздух, жидкости и блоки с хранимым содержимым или особой ролью: в имени `bedrock`,
`unbreakable`, `barrier`, `chest`, `bench`, `container`, `portal`, `spawner`, `door`, `bed`, `sign`.

## Вид шаров

Текстуры рисует `tools\make_orbs.py` (по образцам из аниме): красный с тёмным кольцом у ядра
и искрами, фиолетовый с молниями, синий с вихрем. Каждая 48x48, и квадрат в модели тоже 48x48,
поэтому масштабы моделей уменьшены вдвое (0.75 / 1.25 / 2 / 3), а размер в игре прежний.
Фиолетовый шар теперь виден (раньше был только след). Обновлённый пак лежит в `pack\HytaleMod_TriOrb`,
полный комплект для установки в `release\` и `TriOrb_full.zip`.

```powershell
py -I E:\Projects\Games\HytaleTriOrb\tools\make_orbs.py E:\Projects\Games\HytaleTriOrb\pack\textures E:\Projects\Games\HytaleTriOrb\pack\preview.png
```

## Команда /satoro

`/satoro` (или `/satoru`) включает способности без предмета: ЛКМ — синий шар, ПКМ — красный,
клавиша первой способности — фиолетовый. Плагин записывает их в компонент `Interactions` на самом игроке;
сервер берёт действия игрока раньше действий предмета в руке, поэтому обычные удары и действия
любого предмета заменяются. Повторная команда возвращает прежние действия. Команда доступна всем
(`requireNoPermission`). Код: `plugin/src/com/pointbreak22/triorb/SatoroCommand.java`.

## Способности режима /satoro (плагин)

- ЛКМ / ПКМ: синий / красный шар; зарядка (шарик в ладони `HandOrbSystem`, анимация `Server/Item/Animations/TriOrb.json`),
  в полёте тянет/толкает мобов и блоки (`OrbFlightSystem`), при попадании взрыв (`OrbImpactSystem`).
- Клавиша способности: фиолетовый луч-репульсор (`PurpleBeamSystem`): снаряд-метка TriOrb_Purple_TierN сразу убирается,
  луч фиксирован по направлению выстрела, длительность/длина/радиус/урон по уровню.
- Shift (начало ускорения): блинк (`BlinkSystem`): на блок до 200 — ходьба; в воздух (до 200 по горизонтали, до 20 вверх) — полёт (FlyMode.Allowed).
- «Бесконечность» (`Infinity`): снаряды тормозят в радиусе 5 и замирают в 1.4 блока; урон от сущностей и снарядов отменяется.
- Все системы обёрнуты в `Safe.run`: ошибка пишется в лог, мир не падает. Плагин собирается под релиз (`build.ps1`),
  API, которое различается между 0.7.7 и 0.8.0 (например конструктор WorldParticle), не использовать.

## Установка

Скопируйте `release\HytaleMod_TriOrb` и `release\TriOrbPhysics.jar` (или `plugin\TriOrbPhysics.jar`) в `E:\Games\Hytale Game\UserData\Mods\`
рядом с папкой `HytaleMod_TriOrb`. Сервер загружает оттуда и паки, и jar-плагины.

## Сборка

```powershell
E:\Projects\Games\HytaleTriOrb\plugin\build.ps1
```

Сервер собран под Java 25, а на этом ПК есть только JDK 23. Поэтому компиляция идёт против копии
`HytaleServer.jar` с пониженным номером версии классов: `tools\HytaleServer-api67.jar`, её делает
`tools\Downgrade.java`. Плагин получается в формате Java 23 и работает на встроенной в игру Java 26.
После обновления игры пересоздайте копию:

```powershell
& 'C:\Users\POINTBREAK22\.jdks\openjdk-23.0.2\bin\java.exe' -cp E:\Projects\Games\HytaleTriOrb\tools\out Downgrade 'E:\Games\Hytale Game\install\release\package\game\latest\Server\HytaleServer.jar' E:\Projects\Games\HytaleTriOrb\tools\HytaleServer-api67.jar
```

Инструменты для разбора API: `tools\insp.ps1 dump <класс>` (сигнатуры через рефлексию),
`tools\jp.ps1 <класс>` (байт-код через javap), `tools\jgrep.ps1 <строка>` (поиск по классам).

## Проверено

- Плагин и пак загружаются сервером 0.8.0-pre.7 (сборка по умолчанию под пре-релиз; `build.ps1 -Channel release` под 0.7.7): в логе
  `[TriOrbPhysics|P] TriOrb: blocks now react to Blue (pull) and Red (push) orbs`.
- Сам полёт блоков в игре ещё не проверен: скорость и радиус, возможно, придётся подстроить.

Резервная копия ассет-пака до изменений: `backup\HytaleMod_TriOrb_2026-09-04`.
