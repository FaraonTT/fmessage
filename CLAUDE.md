# CLAUDE.md — fMessage

Инструкция для Claude и справка по проекту. Читай её первой. Список дел — в `task.md`, дорожная карта — в `docs/ROADMAP.md`.

## О проекте

fMessage — Android-мессенджер (Kotlin + Jetpack Compose, Material 3 Expressive) с бэкендом на Supabase. Бюджет 0 ₽: всё на бесплатных тарифах (Supabase Free, GitHub Actions). Владелец и единственный администратор — `void_fworld` (GitHub: FaraonTT).

**Решение заказчика (2026-12-06):** в плане из `update.md` не делаем TURN-сервер (звонки через WebRTC без него ненадёжны, поэтому отложены) и FCM.

## Правила работы

1. Отвечать по-русски.
2. Все файлы одного релиза — одним коммитом (`push_files`).
3. Только Kotlin. APK собирает GitHub Actions. Локально код не компилируется: при ошибке сборки пользователь присылает лог из Actions.
4. **Каждый релиз, меняющий БД, сопровождается SQL**: файл в `supabase/` И текст SQL прямо в ответе пользователю (он выполняет его вручную в SQL Editor). Сначала SQL, потом APK.
5. После каждого релиза обновлять `task.md` и документацию в том же коммите и повышать `versionCode`/`versionName` в `app/build.gradle.kts`. (В 2.0–2.2 это нарушалось, догнано здесь.)
6. В репозиторий не класть секреты (service_role, пароли, ключи подписи). Publishable-ключ Supabase публичный, его можно.
7. GitHub-инструменты без patch: правка файла = переписывание его целиком. Перед правкой прочитать текущую версию из репозитория (`get_file_contents`).
8. В JSON для `push_files` экранировать обратные слэши в regex Kotlin/SQL.
9. Бэкенд-правила (админ, коллекционные имена/номера, Premium, стоимость подарков) проверять на сервере (триггеры, RLS, security definer), а не только в приложении.
10. Ветки: прямой `git push` недоступен, работаем через ветку `release-X.Y` + `push_files` + PR. CI собирает только при push в main (тег `build-N`).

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

Ключ для клиента (publishable, в `Api.kt`): `sb_publishable_6OvkfU7HTxMpDJLg2hXiJA_s-atiT0f`. `service_role` не используется.

## Стек и версии

| Компонент | Версия |
|---|---|
| AGP (со встроенным Kotlin) | 9.5.3 |
| Kotlin / Compose compiler plugin | 2.5.0 |
| Gradle (CI) | 9.9.3 |
| JDK (CI) | 17 (Temurin) |
| compileSdk / targetSdk / minSdk | 37.1 / 35 / 26 |
| applicationId / namespace | `app.fmessage` |
| Compose BOM | 2026.11.01 (material3 1.5.0) |
| activity-compose | 1.13.0 |
| OkHttp | 5.5.1 |
| Coil 3 (`coil-compose`, `coil-network-okhttp`) | 3.6.3 |
| Текущая версия приложения | 2.2 (versionCode 8) |

Без Supabase SDK: OkHttp + `org.json`. Реальное время — опрос. Настройки устройства — SharedPreferences (не DataStore/Room).

## Карта кода (`app/src/main/java/app/fmessage/`)

| Файл | Что внутри |
|---|---|
| `MainActivity.kt` | Activity, `FTheme` (цвета дизайна/акценты/шрифт), корневой Box с фоном дизайна, навигация `App`/`Home`, `Tab` |
| `Design.kt` | fThemes: `Designs` (5 оформлений: палитры, скругления, фон), `appDark()`, `DesignPreview`, `DesignPage` |
| `Fonts.kt` | 21 шрифт, `Typography.withFamily`, `FontsPage` (шрифты лежат в assets, качаются в CI) |
| `Prefs.kt` | Настройки этого устройства: уведомления, тема, шрифт, дизайн, мьют |
| `Notify.kt` | `NotifyService` (foreground-служба, опрос), `Notifier`, приёмники `ActionReceiver`/`BootReceiver` |
| `AuthScreen.kt` | Вход по нику или почте, регистрация с кодом из письма |
| `Api.kt` | Весь доступ к Supabase, `AuthRes`, модели, кэш `nicks`/`avatars`/`handles` |
| `ChatScreens.kt` | Список чатов, переписка, `Bubble` (группировка, время внутри, `StatusMark`) |
| `ChatUi.kt` | Время, разделители дней, `ChatAvatar` |
| `ProfileScreen.kt` | Профиль, редактор, `UsernamesRow` |
| `Gifts.kt` | `VoidStar`, подарки, магазин, `OtherProfile` |
| `Collectible.kt` | Градиент/значок коллекционных, `Handles`/`HandleLine` («@основное · также @…») |
| `SettingsScreen.kt` | Настройки и страницы (`PageHost`: look, design, fonts, notif, privacy, data, account, support, about, premium, stars, faq) |
| `AdminScreen.kt` | Админ-панель |
| `Ui.kt` | `Appear`, `bounceClick`, `Section`, `NavRow`, `toast` и др. |
| `AppIcon.kt` | Варианты значка приложения |

Правила кода: экраны хранят состояние в `remember`; сетевые вызовы — `suspend` в `Api`; ошибки сервера показывать через `Api.problem(...)`.

## Шаблоны работы с Supabase

- `Api.rest(method, path, body, prefer)` → `Pair<код, тело>`; путь без `/rest/v1/`.
- `Api.rows(path)` — GET и массив JSON, оборачивать в `runCatching`.
- RPC: `Api.rest("POST", "rpc/имя", JSONObject()...)`.
- Вложения PostgREST: `select=*,profiles(nick)`; при двух FK — `sender:profiles!sender_id(nick)`.
- Null в JSON — `JSONObject.NULL`, на чтении `isNull(...)`.
- Bucket `profile-media` (публичный, 10 МБ), путь `<uid>/<имя>`; фото чатов — `chat-*`.

## База данных

Таблицы: `profiles`, `profile_details`, `user_settings`, `devices`, `messages`, `channels`, `collectible_usernames`, `collectible_numbers`, `gifts`, `user_gifts`, `faq`, `support_tickets`, `stars_log`, `blocked_users`, `chat_reads`, `login_attempts` (без прямого доступа). Вью `profile_view`.

Функции: `is_admin()`, `is_premium`, `can_message`, `handle_new_user` (триггер регистрации; чистит неподтверждённые аккаунты старше 3 ч), `profiles_guard`, `details_guard`, `admin_*`, `send_gift`, `mark_read`, `edit_message`, `delete_account`, `nick_free(p_nick)` (anon), `login_email(p_nick, p_password)` (отдаёт почту только при верном пароле; 8 ошибок за 15 мин → блокировка 15 мин).

Миграции по порядку: `schema.sql` → `v2_profiles_settings.sql` → `v3_gifts_admin.sql` → `v4_phone_fix.sql` → `v5_chat_features.sql` → `v6_gifts_in_chat.sql` → v7 (чёрный список, chat_reads, delete_account; файл в `supabase/`) → `v8_email_auth.sql`.

Сообщения-подарки: `messages.gift_id`, `messages.gift_price`; создаёт только `send_gift`.

### Настройки Supabase (вручную в панели), актуально с 2.1
- Auth → Email: включён, **Confirm email = ON**.
- Шаблоны «Confirm signup» и «Change Email Address» должны содержать `{{ .Token }}` (код из письма).
- «Secure email change» выключено.
- Встроенный SMTP — около 2 писем в час: нужен свой SMTP (например, Resend).
- Старые аккаунты имеют служебную почту `ник@fmessage.app`; реальную привязывают в Настройки → Аккаунт.
- Админ: `update public.profiles set is_admin = true where nick = 'void_fworld';`
- Нет: CAPTCHA, восстановления пароля.

## Известные ловушки

- CHECK-ограничения: `profile_details_phone_check`, `messages_body_check` (`drop constraint if exists` + `add constraint`).
- Коллекционные номера `+0...` могут быть короче 5 цифр.
- `username` 4–16 символов, `nick` для входа — 3–20.
- Вложенные `Scaffold`: `consumeWindowInsets(pad)` в `Home`.
- AGP 9: плагин `kotlin.android` и `kotlinOptions` не добавлять.
- Coil 3: пакет `coil3.*`, нужен `coil-network-okhttp`.
- Compose 1.13 требует compileSdk 37.1; `targetSdk` 35.
- `Ui.kt` объявляет свой `CircularProgressIndicator()` — намеренно.
- `LoadingIndicator` экспериментальный (`@OptIn(ExperimentalMaterial3ExpressiveApi::class)`).
- Значки: `logo/` копируется в `res/drawable-nodpi` шагом `build.yml`; LAUNCHER-фильтр только у activity-alias.
- **Шрифты** (`app/src/main/assets/fonts/`) не в git (`.gitignore`): шаг CI «Download fonts» качает их из google/fonts (OFL). Нет файла — `FontFamily.Default`. У Google Sans Flex нет кириллицы.
- `NotifyService` — foreground-служба типа `specialUse`; каналы уведомлений создаются на каждую комбинацию звук/вибрация (у канала нельзя менять звук после создания).
- fThemes: у не-Standard дизайнов `background`/`surface` прозрачные, фон рисует корневой `Box` в `App`; новые `Scaffold` ставить с `containerColor = Color.Transparent`, иначе фон не виден.

## Конфиги

Источник правды — сами файлы: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `.github/workflows/build.yml`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/values/themes.xml`. Копии в этом файле устаревали и удалены — читать из репозитория.

Константы (`Api.kt`): `URL = https://rcyyqhdpugcksoxefurm.supabase.co`, `KEY = sb_publishable_...`. SharedPreferences `s`: `t`, `r`, `u`, `n`, `dev`, `theme`, `dyn`, `acc`; `cfg`: настройки устройства (`Prefs`).

Разрешения манифеста (2.0+): INTERNET, POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, RECEIVE_BOOT_COMPLETED, VIBRATE; `MainActivity` exported, `launchMode=singleTop`; служба `.NotifyService`, приёмники `.ActionReceiver`, `.BootReceiver`.
