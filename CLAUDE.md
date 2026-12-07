# CLAUDE.md — fMessage

Инструкция для Claude и справка по проекту. Читай её первой. Список дел — в `task.md` old и в ROADMAP.MD .

## О проекте

fMessage — Android-мессенджер (Kotlin + Jetpack Compose, Material 3) с бэкендом на Supabase. Бюджет 0 ₽: всё на бесплатных тарифах (Supabase Free, GitHub Actions). Владелец и единственный администратор — пользователь `void_fworld` (GitHub: FaraonTT).

## Правила работы

1. Отвечать по-русски.
2. Все файлы одного релиза — одним коммитом (`push_files`). История: v1.2 ушла двумя коммитами, это ошибка, не повторять.
3. Только Kotlin. APK собирает GitHub Actions. Локально код не компилируется: проверять успех сборки можно по `list_releases` (релиз `build-N` создаётся только после успешной сборки) и `list_commits` (пользователь часто чинит ошибки вручную — эти коммиты нужно учитывать, см. правило 7); при ошибке сборки пользователь присылает лог из Actions.
4. **Каждый релиз, меняющий БД, сопровождается SQL**: файл в `supabase/` И текст SQL прямо в ответе пользователю (он выполняет его вручную в SQL Editor). Раньше забывали — не забывать.
5. После каждого релиза обновлять `task.md` (что сделано / планы) и повышать `versionCode`/`versionName` в `app/build.gradle.kts`.
6. В репозиторий не класть секреты (service_role, пароли, ключи подписи). Publishable-ключ Supabase публичный по задумке, его можно.
7. GitHub-инструменты без patch: правка файла = переписывание его целиком. Перед правкой прочитать текущую версию из репозитория (`get_file_contents`), не полагаться на память: владелец правит файлы вручную (импорты в NavStubs.kt и Games.kt, чистка Groups.kt).
8. В JSON для `push_files` экранировать обратные слэши в regex Kotlin/SQL (`\\d`, `\\+`).
9. Бэкенд-правила (права админа, коллекционные имена/номера, Premium, стоимость подарков) должны проверяться на сервере (триггеры, RLS, security definer функции), а не только в приложении.
10. Импорты Kotlin: все ошибки сборки до сих пор были забытыми импортами (`dp`, `horizontalScroll`). Перед пушем сверять каждый используемый символ (`dp`, `sp`, `clickable`, `background`, `border`, `horizontalScroll`, `verticalScroll`, `rememberScrollState`, `clip`, иконки); в новых файлах брать `androidx.compose.foundation.*`, `foundation.layout.*`, `material3.*`, `runtime.*`.

## Ссылки

| Что | Где |
|---|---|
| Репозиторий | https://github.com/FaraonTT/fmessage |
| Сборки (Actions) | https://github.com/FaraonTT/fmessage/actions |
| APK (Releases) | https://github.com/FaraonTT/fmessage/releases |
| Supabase API URL | https://rcyyqhdpugcksoxefurm.supabase.co |
| Supabase панель | https://supabase.com/dashboard/project/rcyyqhdpugcksoxefurm |
| SQL Editor | https://supabase.com/dashboard/project/rcyyqhdpugcksoxefurm/sql/new |
| Auth → Providers | https://supabase.com/dashboard/project/rcyyqhdpugcksoxefurm/auth/providers |
| Storage | https://supabase.com/dashboard/project/rcyyqhdpugcksoxefurm/storage/buckets |

Ключ для клиента (publishable, лежит в `Api.kt`): `sb_publishable_6OvkfU7HTxMpDJLg2hXiJA_s-atiT0f`. `service_role` в проекте не используется и никогда не пишется в код.

## Стек и версии (обновлены 2026-12-05)

| Компонент | Версия |
|---|---|
| Android Gradle Plugin (со встроенным Kotlin) | 9.5.3 |
| Kotlin / Compose compiler plugin (`org.jetbrains.kotlin.plugin.compose`) | 2.5.0 |
| Gradle (в CI) | 9.9.3 |
| JDK (в CI) | 17 (Temurin) |
| compileSdk / targetSdk / minSdk | 37.1 / 35 / 26 |
| applicationId / namespace | `app.fmessage` |
| Compose BOM | 2026.11.01 |
| `androidx.compose.material3:material3` | по BOM (1.5.0) |
| `androidx.compose.material:material-icons-extended` | по BOM (1.7.8) |
| `androidx.compose.ui:ui` | по BOM (1.13.0) |
| `androidx.activity:activity-compose` | 1.13.0 |
| `com.squareup.okhttp3:okhttp` | 5.5.1 |
| `io.coil-kt.coil3:coil-compose` и `coil-network-okhttp` | 3.6.3 |
| GitHub Actions | `actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`, `actions/upload-artifact@v7`, `softprops/action-gh-release@v3` |
| Бэкенд | Supabase (Auth, PostgREST, Storage, Postgres) |

Без Supabase SDK: всё работает через OkHttp + `org.json` (Android). Реальное время — опрос раз в 2–3 секунды.

## Карта кода (`app/src/main/java/app/fmessage/`)

| Файл | Что внутри |
|---|---|
| `MainActivity.kt` | Activity, тема `FTheme` + `accents`, навигация `App`/`Home`, пять вкладок дока `Tab` (Чаты, Обзор, Игры, Профиль, Настройки); внутри вкладки «Чаты» полоса `GroupsStrip` над `ChatsScreen`; маршруты `user:`, `chat:`, `group:` и страницы (`page:gifts`, `page:admin`, `page:addaccount`, остальные — `PageHost`); весь экран обёрнут в `key(Api.accountEpoch)`, поэтому при смене аккаунта всё загружается заново |
| `AuthScreen.kt` | Вход и регистрация только по нику и паролю; с `onBack` — экран «Добавить аккаунт» |
| `Accounts.kt` | `AccountBar`: полоса аккаунтов над настройками (переключение и «Добавить») |
| `Groups.kt` | Группы и каналы (SQL v10): `GroupsStrip` (мои чаты, создать, вступить по адресу), `GroupChat` (переписка, опрос раз в 3 с, удалить/покинуть) |
| `Games.kt` | fGames (SQL v11): `GamesTab` — меню, крестики-нолики с другом (`TttList`, `TttBoard`, опрос 2 с), Memory, Угадай слово, Reaction, статистика и таблица лучших; внутренняя навигация — строковое состояние `screen` + `BackHandler` |
| `Stories.kt` | fStories (SQL v12): `StoriesOverview` (лента, мои истории, архив), `StoryViewer` (полноэкранный просмотр, автопереход 5 с, реакции, ответ), `CreateStoryDialog` (текст или фото, аудитория), сжатие фото `readJpeg` |
| `Api.kt` | Весь доступ к Supabase (Auth, REST, Storage), модели `Msg`, `ChatPreview`, `Profile`, кэш `nicks`/`avatars`; несколько аккаунтов (`accounts`, `accountLimit`, `switchTo`, `setPremium`, `accountEpoch`; список хранится в SharedPreferences ключ `accs`) |
| `ChatScreens.kt` | Список чатов, переписка (`Bubble`: ответы, редактирование, удаление, фото, статусы ✓/✓✓) |
| `ChatUi.kt` | Время, разделители по дням, `ChatAvatar` |
| `ProfileScreen.kt` | `ProfileView` (свой/чужой), `EditProfile`, `MusicRow`, загрузка медиа |
| `Gifts.kt` | `VoidStar` (иконка, рисуется кодом), карточки/сетка подарков, `GiftsContent` (магазин и мои подарки), `GiftsPage` (обёртка со Scaffold, страница `page:gifts`), `OtherProfile` |
| `NavStubs.kt` | Тонкая обёртка `OverviewTab` → `StoriesOverview` (имя файла историческое) |
| `Collectible.kt` | Градиент и значок коллекционных, `prettyPhone`, `isCollectibleName`, `loadOwned` |
| `SettingsScreen.kt` | Настройки (принимает `isAdmin`, показывает раздел «Администрирование»), диалоги, страницы fPremium / fStars / FAQ (`PageHost`), `HeroCard` |
| `AdminScreen.kt` | Админ-панель (пользователи, обращения, FAQ, подарки, коллекционные), `FormDialog` (общая форма «поля → запрос», используется и в Groups/Games), `bad()`; открывается как страница `page:admin`, доступна только `isAdmin` |
| `Ui.kt` | `Appear`, `bounceClick`, `Section`, `NavRow`, `IconBadge`, `toast`, `Loading`, `LocalDockSpace` |
| `AppIcon.kt` | Варианты значка приложения, переключение activity-alias, `IconDialog` |

Правила кода: экраны хранят состояние в `remember`; сетевые вызовы — `suspend` в `Api`; ошибки сервера показывать через `Api.problem(...)` (он достаёт `message` из `raise exception` в Postgres).

## Шаблоны работы с Supabase

- `Api.rest(method, path, body, prefer)` → `Pair<код, тело>`; путь без `/rest/v1/` (например `profiles?id=eq.$uid&select=*`).
- `Api.rows(path)` — GET и массив JSON. Оборачивать в `runCatching`.
- RPC: `Api.rest("POST", "rpc/имя_функции", JSONObject()...)`.
- Вложения PostgREST: `select=*,profiles(nick)`; если два внешних ключа на одну таблицу — с подсказкой: `sender:profiles!sender_id(nick)`.
- Нулевые значения в JSON — `JSONObject.NULL`; на чтении проверять `isNull(...)` (`optString` вернёт строку `"null"`).
- Файлы: bucket `profile-media` (публичный, 10 МБ, jpeg/png/webp/mp3/m4a/ogg/aac), путь `<uid>/<имя>`; в этом же bucket лежат и фото из чатов (`chat-*`) и фото историй (`story-*`).

## База данных

Таблицы: `profiles`, `profile_details` (приватные: телефон, дата рождения, адрес, часы), `user_settings`, `devices`, `messages`, `channels` (канал, привязанный к профилю), `collectible_usernames`, `collectible_numbers`, `gifts`, `user_gifts`, `faq`, `support_tickets`, `stars_log`, `group_chats` / `group_members` / `group_messages` (группы и каналы, v10; не путать с `channels`), `ttt_games` / `game_results` (игры, v11), `stories` / `story_views` / `story_reactions` (истории, v12). Вью: `profile_view` (маскирует телефон/дату рождения по настройкам, адрес и часы показывает только у Premium).

Функции: `is_admin()` (только ник `void_fworld` + флаг), `is_premium`, `can_message`, `handle_new_user` (триггер регистрации), `profiles_guard` / `details_guard` (триггеры проверок), `admin_grant_username`, `admin_grant_number`, `admin_grant_stars`, `admin_set_premium`, `send_gift`, `mark_read`, `edit_message`, `is_chat_member`, `can_post_chat`, `create_chat`, `join_by_slug`, `ttt_start`, `ttt_move`, `game_submit`, `game_leaderboard`, `has_chat_with`, `can_see_story`, `story_create`, `story_view`, `story_react`.

Миграции (выполнять по порядку): `supabase/schema.sql` → `v2_profiles_settings.sql` → `v3_gifts_admin.sql` → `v4_phone_fix.sql` → `v5_chat_features.sql` → `v6_gifts_in_chat.sql` → `v7_settings_privacy.sql` → `v8_email_auth.sql` → `v9_no_nick_cooldown.sql` → `v10_groups.sql` → `v11_games.sql` → `v12_stories.sql`.

Сообщения-подарки: `messages.gift_id`, `messages.gift_price`; создаёт только `send_gift`, вручную их нельзя вставить, изменить или удалить.

Группы и каналы (2.5): группа — пишут все участники, канал — только владелец (`can_post_chat`). Создание и вступление по адресу только через RPC `create_chat` / `join_by_slug` (прямой INSERT в `group_chats`/`group_members` запрещён RLS). Лимит 10 групп/каналов на владельца. Вверху вкладки «Чаты» полоса чипов (`GroupsStrip`). Не сделано: список участников, инвайт-ссылки, медиа, счётчики непрочитанных, уведомления, сообщества.

Игры (2.6): крестики-нолики — прямой INSERT/UPDATE в `ttt_games` запрещён, всё через `ttt_start`/`ttt_move` (сервер проверяет очередь, клетку, победу и ничью и пишет `game_results`). Результаты Memory/Слово/Reaction пишет клиент через `game_submit` (сервер проверяет диапазоны и частоту, но не честность игры). Таблица лучших — глобальный топ-10 (`game_leaderboard`), списка друзей в проекте нет. Не сделано: приглашения из чата, уведомления о ходе, другие игры, достижения.

Истории (2.7): публикация только через RPC `story_create` (сервер проверяет тип, длину, что фото лежит в папке автора, лимит 30 в сутки). Аудитория `everyone` / `chats` (есть личная переписка, `has_chat_with`) / `only_me` — в RLS. История живёт 24 часа (`expires_at`), потом видна только автору (архив), поэтому лента всегда фильтрует `expires_at=gt.<сейчас>`. Просмотры и реакции — только через `story_view`/`story_react`; ответ на историю — обычное личное сообщение. Не сделано: видео, списки аудитории по людям, уведомления о новых историях, поворот фото по EXIF.

Настройки Supabase (вручную в панели): Auth → Email включён, **Confirm email выключен** (с 2.4 регистрация только по нику и паролю: на служебную почту письмо не придёт, а v8 удаляет неподтверждённые аккаунты через 3 часа), регистрация новых пользователей разрешена. Вход по нику: приложение подставляет служебную почту `ник@fmessage.app`. Администратор назначается запросом `update public.profiles set is_admin = true where nick = 'void_fworld';` (после регистрации этого ника).

## Несколько аккаунтов (2.4)

- Список аккаунтов (uid, ник, access/refresh-токены, id устройства, флаг fPremium) — в SharedPreferences `s`, ключ `accs`; активный аккаунт по-прежнему в `t`/`r`/`u`/`n`/`dev` (старые установки переносятся в список в `Api.init`).
- Лимит: 3 аккаунта, 4 если хотя бы на одном fPremium (`Api.accountLimit`). Проверяется только в приложении.
- `Api.switchTo(uid)` меняет активный аккаунт и увеличивает `accountEpoch`; `Api.logout()` удаляет активный аккаунт и переключает на следующий (если остались), иначе показывается экран входа (`sessionEnds`).
- Уведомления (`NotifyService`) работают только для активного аккаунта.

## Известные ловушки

- Имена встроенных CHECK-ограничений: `profile_details_phone_check`, `messages_body_check` (менять через `drop constraint if exists` + `add constraint`).
- Коллекционные номера `+0...` могут быть короче 5 цифр (`+0000`); обычные — 5–15 цифр и не начинаются с `+0`.
- Имя пользователя (`username`) 4–16 символов, ник для входа (`nick`) — другое поле (3–20).
- Вложенные `Scaffold`: внешний `Home` передаёт `consumeWindowInsets(pad)`, иначе двойные отступы.
- Иконки Material берутся из `material-icons-extended`; при ошибке «Unresolved reference» заменить иконку.
- Фото чатов и историй лежат в публичном bucket: любой, у кого есть ссылка, видит картинку (аудитория истории защищает запись, но не сам файл в Storage).
- AGP 9: Kotlin встроен, плагин `org.jetbrains.kotlin.android` и блок `kotlinOptions` не добавлять.
- Coil 3: пакет `coil3.*`; без `coil-network-okhttp` картинки по URL не загружаются.
- Compose 1.13 требует compileSdk 37.1. `targetSdk` оставлен 35: его повышение меняет поведение приложения и требует проверки на устройстве.
- `Ui.kt` объявляет свой `CircularProgressIndicator()` без аргументов: он намеренно перекрывает material3 в файлах с `material3.*` и показывает `ContainedLoadingIndicator`.
- `LoadingIndicator` в Material3 1.5.0 ещё экспериментальный: нужен `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`.
- Значки: картинки лежат в `logo/`, шаг в `build.yml` копирует их в `res/drawable-nodpi` перед сборкой (в репозитории этой папки нет). LAUNCHER-фильтр только у activity-alias, не у `MainActivity`.
- Док из пяти вкладок (`Tab`: Chats, Overview, Games, Profile, Settings); Подарки и Админ-панель — не вкладки, а страницы (`page:gifts`/`page:admin`) поверх `AnimatedContent` в `App()`. Вкладка «Обзор» — это истории (`OverviewTab` → `StoriesOverview`).
- В `App()` не называть локальную переменную `key`: она перекрывает функцию Compose `key(...)` (сейчас маршрут хранится в `route`).
- В странице «Аккаунт и устройства» (`AccountPage`) остался раздел «Почта» (привязка почты по коду): он не влияет на вход по нику.
- Не писать `x?.let { ...; state = v }` для смены состояния с иначе-веткой: читаемее и надёжнее `val x = ...; if (x != null) {...} else ...`.
- Полноэкранный просмотр историй рисуется внутри вкладки «Обзор» (не поверх дока): док-бар в нём перекрыт непрозрачным Box (`Home` рисует док поверх контента, видеопросмотр открывается под ним). Если док мешает, перенести просмотр в отдельный маршрут `story:` в `App()`.

## Конфиги (копия состояния на момент версии 1.9; источник правды — сами файлы)

### `settings.gradle.kts`
```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "fMessage"
include(":app")
```

### `build.gradle.kts` (корень)
```kotlin
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
```

### `gradle.properties`
```properties
org.gradle.jvmargs=-Xmx2g
android.useAndroidX=true
kotlin.code.style=official
```

### `app/build.gradle.kts`
```kotlin
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.fmessage"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "app.fmessage"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "2.7"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("io.coil-kt.coil3:coil-compose:3.6.3")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.6.3")
}
```

### `.github/workflows/build.yml`
```yaml
name: Build APK
on:
  push:
    branches: [main]
  workflow_dispatch:
permissions:
  contents: write
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v7
      - uses: actions/setup-java@v6
        with:
          distribution: temurin
          java-version: 17
      - uses: gradle/actions/setup-gradle@v6
        with:
          gradle-version: '9.9.3'
          cache-provider: basic
      - name: Copy app icons from logo/
        run: |
          d=app/src/main/res/drawable-nodpi
          mkdir -p $d
          cp logo/new.jpg $d/icon_new.jpg
          cp logo/new-pixel.jpg $d/icon_new_pixel.jpg
          cp logo/default.jpg $d/icon_default.jpg
          cp logo/def-pixel.jpg $d/icon_def_pixel.jpg
          cp logo/new-corrupted.jpg $d/icon_new_corrupted.jpg
      - run: gradle assembleDebug --no-daemon
      - run: cp app/build/outputs/apk/debug/app-debug.apk fMessage.apk
      - uses: actions/upload-artifact@v7
        with:
          name: fMessage-apk
          path: fMessage.apk
      - uses: softprops/action-gh-release@v3
        with:
          tag_name: build-${{ github.run_number }}
          name: fMessage build ${{ github.run_number }}
          files: fMessage.apk
```

### `app/src/main/AndroidManifest.xml`
```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.INTERNET" />
    <application
        android:label="fMessage"
        android:icon="@mipmap/ic_new"
        android:theme="@style/Theme.FMessage"
        android:enableOnBackInvokedCallback="true">
        <activity
            android:name=".MainActivity"
            android:exported="true"
            android:windowSoftInputMode="adjustResize" />
        <activity-alias
            android:name=".IconNew"
            android:targetActivity=".MainActivity"
            android:icon="@mipmap/ic_new"
            android:enabled="true"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
        <activity-alias
            android:name=".IconNewPixel"
            android:targetActivity=".MainActivity"
            android:icon="@mipmap/ic_new_pixel"
            android:enabled="false"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
        <activity-alias
            android:name=".IconDefault"
            android:targetActivity=".MainActivity"
            android:icon="@mipmap/ic_default"
            android:enabled="false"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
        <activity-alias
            android:name=".IconDefPixel"
            android:targetActivity=".MainActivity"
            android:icon="@mipmap/ic_def_pixel"
            android:enabled="false"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
        <activity-alias
            android:name=".IconExclusive"
            android:targetActivity=".MainActivity"
            android:icon="@mipmap/ic_exclusive"
            android:enabled="false"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity-alias>
    </application>
</manifest>
```

### `app/src/main/res/values/themes.xml`
```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <style name="Theme.FMessage" parent="android:Theme.Material.NoActionBar" />
</resources>
```

### Константы приложения (`Api.kt`)
```kotlin
const val URL = "https://rcyyqhdpugcksoxefurm.supabase.co"
const val KEY = "sb_publishable_6OvkfU7HTxMpDJLg2hXiJA_s-atiT0f"
```
Локальные настройки клиента (SharedPreferences `s`): `t` (access token), `r` (refresh token), `u` (user id), `n` (ник), `dev` (id устройства), `theme`, `dyn`, `acc`, `accs` (список аккаунтов, JSON).
