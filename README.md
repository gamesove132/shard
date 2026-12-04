# Shard 1.0.0 (Paper 1.21.1, Java 21)

> Увага: проєкт ще НЕ компілювався з Paper API і не тестувався на сервері.

## Збірка та встановлення
1. Встанови JDK 21 і Maven.
2. У папці з `pom.xml`: `mvn clean package`.
3. Скопіюй `target/Shard-1.0.0.jar` у `plugins/` і перезапусти сервер.

## Команди
`/shard`, `create <id> [тип]`, `edit`, `delete`, `give <гравець> <id> [к-сть]`,
`list`, `info`, `tutorial`, `reload`, `pack`, `help`.
Права: `shard.admin`, `shard.edit`, `shard.give`, `shard.reload`, `shard.pack`, `shard.use`.
LuckPerms: `/lp group admin permission set shard.admin true`

## Предмет (plugins/Shard/items/<id>.yml)
Типи: SHARD, SWORD, AXE, BOW, CROSSBOW, ARMOR, HELMET, TOOL, CUSTOM.
Поля: type, name, lore, material, rarity, texture, model-data, effects (ефект: рівень),
attributes, abilities, events, item-cooldown (секунди), arrow-damage (луки).
Атрибути: armor, armor_toughness, max_health, knockback_resistance, movement_speed,
attack_damage, attack_speed, mining_speed. Шанс криту: здібність `critical`.

Шард: лише матеріал, який не є блоком, їжею чи спорядженням.

## Здібності (abilities/<id>.yml)
event, chance (%), cooldown (с), below-health, lethal-only, actions.

## Події
on_equip, on_unequip, on_hit, on_kill, on_right_click, on_left_click, on_shoot,
on_arrow_hit, on_block_break, on_take_damage, on_sneak, on_low_health.

## Дії
potion_effect (effect, amplifier 1 = рівень I, duration у секундах, target),
damage, damage_multiplier, lightning, lifesteal, heal, ignite, knockback, revive,
particle, sound, message, remove_owned_effects.
Дії шкоди працюють у подіях удару та влучання.

## Текстури
1. PNG 16x16 (або 32x32) з прозорим фоном, назва з a-z, 0-9, _.
2. Поклади в `plugins/Shard/textures/`.
3. У предметі: `texture: fire_shard` і унікальний `model-data: 1001`.
4. `/shard pack` створить `resourcepack/Shard.zip`.
5. Завантаж ZIP на хостинг із прямим посиланням, у `server.properties` вкажи
   `resource-pack=<посилання>` і `resource-pack-sha1=<sha1>`, перезапусти сервер.
Після зміни model-data видай предмет наново.

## Чого ще немає
- GUI не редагує скрипти, звуки, частинки, кулдауни й параметри здібностей (лише YAML).
- Немає окремого розділу "Мої предмети" та меню налаштувань.
- Папки effects/, scripts/, data/ створюються, але не використовуються.
- Власні 3D-моделі не підтримуються. Компонент item_model з'явився лише в 1.21.2.
- Готових PNG у комплекті немає. Натяг лука/арбалета з власною текстурою не анімується.
- Зміни предмета не оновлюють назву та вигляд уже виданих копій.
