# TriOrb — мод для Hytale ("Infinity Marble", тема Сатору Годжо)

Предмет — маленький невзрачный чёрный шарик ("Infinity Marble"), зажатый в кулаке
(не похож на оружие). Три способности, вдохновлённые техниками Годжо:

| Кнопка | Способность | Эффект |
|---|---|---|
| ЛКМ (удержание) | Синий шар | притягивает сущности к точке попадания |
| ПКМ (удержание) | Красный шар | отталкивает сущности от точки попадания |
| "Я" / Ability1 (удержание) | Фиолетовый шар | разрушает блоки (дерево/земля/камень/руды) и наносит урон в радиусе |

Все три способности используют **заряд по времени удержания** — чем дольше
держите кнопку, тем больше радиус и сила эффекта (4 уровня: <0.5с, 0.5-1с,
1-1.5с, 1.5с+).

## Установка

Скопируйте содержимое этой папки (файлы `manifest.json`, `Common/`, `Server/`)
в `E:\Games\Hytale Game\UserData\Mods\HytaleMod_TriOrb\` (папка `Mods` —
глобальная, подтверждена как сканируемая сервером в реальном логе). Выдать
предмет: `give Weapon_Infinity_Marble`.

## Структура (актуальная, после чистки мёртвого кода)

```
manifest.json                                    -- обязателен, без него мод не грузится вообще
Common/Items/
  Weapons/TriOrb/TriOrb_Focus.blockymodel+_Texture.png   -- модель предмета (кристалл-осколок)
  Projectiles/TriOrb_Blue.blockymodel                     -- копия настоящей модели Fireball
  Projectiles/TriOrb_Red.blockymodel                      -- копия настоящей модели Iceball
  Projectiles/TriOrb_Purple_Laser.blockymodel+.png        -- невидимая геометрия (виден только Trail)
Server/
  Item/Items/Weapon/TriOrb/Weapon_Infinity_Marble.json    -- сам предмет
  Item/RootInteractions/Weapons/TriOrb/                   -- точки входа Primary/Secondary/Ability1
    (это ссылки-обёртки {"Interactions":["Id"]}, НЕ копии контента!)
  Item/Interactions/Weapons/TriOrb/
    TriOrb_Primary.json / TriOrb_Secondary.json / TriOrb_Ability1.json
      -- Type:"Charging", 4-уровневая карта "0.0"/"0.5"/"1.0"/"1.5" -> Launch_TierN
    TriOrb_Cast_{Blue,Red,Purple}_Launch_Tier{0,1,2,3}.json
      -- Type:"LaunchProjectile", ProjectileId -> соответствующий Tier-снаряд
  Models/Projectiles/TriOrb/{TriOrb_Blue,TriOrb_Red,TriOrb_Purple_Laser}.json
      -- регистрация ModelAsset (Model+Texture+HitBox+Light[+Trails])
  Projectiles/Weapons/TriOrb/{TriOrb_Blue,TriOrb_Red,TriOrb_Purple}_Tier{0,1,2,3}.json
      -- физика снаряда + встроенный ExplosionConfig (Knockback/DamageBlocks)
  Entity/Trails/TriOrb_Purple.json                        -- фиолетовый светящийся шлейф
  MacroCommands/Kit_Infinity.json                         -- "give Weapon_Infinity_Marble" одним макросом
```

## Ключевые открытия (пригодятся, если будете editировать сами)

- **`manifest.json`** обязателен (поля `Group`/`Name`/`Version`/`ServerVersion`/
  `IncludesAssetPack`), иначе пак молча пропускается со строкой
  `missing or invalid manifest.json` в логе.
- **`RootInteraction` ≠ копия `Interaction`.** Это файл-ссылка:
  `{"Interactions": ["RealInteractionId"]}`. Настоящая логика лежит только в
  `Interactions/`.
- **`ProjectileId` в `LaunchProjectile`** ищет asset типа `Projectile` в
  `Server/Projectiles/`, а НЕ в `Server/ProjectileConfigs/` (это отдельная,
  нерабочая для этой цели система, которую мы использовали по ошибке
  на раннем этапе).
- **`Appearance`** в `Server/Projectiles/*.json` ссылается на `ModelAsset` из
  `Server/Models/Projectiles/*.json` — отдельная регистрация модели/текстуры,
  которая должна существовать отдельно от самого `.blockymodel`.
- **`SticksVertically: true`** нужен, иначе взрыв не засчитывает попадание
  сбоку. Плюс **обязательно ненулевая `Gravity`** (у нас `3`) — со строго
  горизонтальной траекторией (`Gravity: 0`) боковые попадания по стенам не
  регистрировались вообще, только "сверху вниз".
- **`DeadTime: 0` + `DeadTimeMiss: 0` + `HitParticles`+`MissParticles`+
  `DeathParticles`+`DeathEffectsOnHit: true`** — комбо для мгновенного взрыва
  без задержки (взято из реального `Bomb_Potion_Poison.json`).
- **`Charging` поддерживает дробные пороги** (`"0.0"`, `"0.5"`, ...) как
  ключи `Next` — подтверждено в реальном `Weapon_Stick_Fire_Shoot_Base.json`.
- **`Trails`** в `ModelAsset` (`[{"TrailId": "...", "TargetNodeName": "..."}]`)
  привязывает светящийся шлейф — `LifeSpan` там обязан быть **целым числом**
  (дробное вызывает `NumberFormatException` и рушит весь ассет-каскад).
- **`VoidImpact`** — готовый фиолетовый/потусторонний эффект удара в игре
  (вместо стандартного оранжевого `Explosion_Medium`).

## Известные ограничения (проверено, что НЕ работает)

- **Нет тика во время полёта снаряда** (`ProjectileTick` — не существующее
  поле, движок падает с `CodecException` при попытке его использовать).
  Поэтому все эффекты срабатывают только в момент попадания/подрыва, не
  "по пути" полёта.
- **Нет способа физически передвинуть блок** (телепорт/сдвиг с сохранением
  блока). Только разрушение (`DamageBlocks`) или отталкивание/притяжение
  **сущностей** через `Knockback`. Ближайшая смежная система в движке —
  `CarriedBlock`/`CarryBlockInteraction` (поднять один блок руками), но она
  завязана на ручное прицеливание игрока, не на автоматику по снаряду.
- **Нет статус-эффекта гравитации/левитации** в игре, который можно было бы
  навесить временно.
- **`NodeEditor.exe`** (визуальный скриптинг, идёт с игрой) проверен — все
  3 доступных workspace (ИИ мобов, генерация мира, кисти творческого режима)
  не покрывают боевые способности в реальном времени.
