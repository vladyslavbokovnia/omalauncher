# owl-voice-bar

Виджеты на owl для Omalauncher: нижняя панель с микрофоном, диктовка, голосовая панель и чтение вслух. Это обычные `.owl`-файлы: после установки они работают на тех же действиях, что и любой виджет.

| файл | что это | нужный лаунчер |
|---|---|---|
| `widgets/ai-bar-voice.owl` | нижняя панель на owl: недавние приложения, поле ввода, меню агентов, микрофон | любой (owl 15) |
| `widgets/voice-input.owl` | плитка диктовки: ask, copy, печать в окно Linux | любой (owl 15) |
| `panels/voice.owl` | редактируемая голосовая панель на весь экран; использует общую с оригинальным Voice сессию | форк с OWL 34 |
| `widgets/read-aloud.owl` | текст в поле читается вслух (`speak`, `speakStop`) | этот форк, owl 33 |

## Установка

В терминале лаунчера (нужен Linux). Папка виджетов — `~/.config/omalauncher/widgets`:

```sh
mkdir -p ~/.config/omalauncher/widgets
B=https://raw.githubusercontent.com/vladyslavbokovnia/omalauncher/main/owl-voice-bar
curl -fsSL -o ~/.config/omalauncher/widgets/ai-bar-voice.owl $B/widgets/ai-bar-voice.owl
curl -fsSL -o ~/.config/omalauncher/widgets/voice-input.owl $B/widgets/voice-input.owl
curl -fsSL -o ~/.config/omalauncher/widgets/voice.owl https://raw.githubusercontent.com/vladyslavbokovnia/omalauncher/feature/owl-voice-session-api-mainline/owl-voice-bar/panels/voice.owl
curl -fsSL -o ~/.config/omalauncher/widgets/read-aloud.owl $B/widgets/read-aloud.owl
```

Ссылку для установки через лаунчер (как у поделенных виджетов) даёт `python3 scripts/share-link.py widgets/ai-bar-voice.owl`. Панель выбирается в настройках › gestures (`double-tap = "voice.owl"`). Для неё сначала установи APK из ветки `feature/owl-voice-session-api-mainline`: исходная версия лаунчера не знает OWL API 34. После слияния PR ссылку на панель можно будет переключить на `main`.

## Ограничения

- В панели `voice.owl` `on said.final` отправляет распознанную фразу прямо в общую Voice-сессию; триггер работает только пока открыто приложение или экран.
- `typeText` печатает только в окно Linux, которое сейчас принимает ввод.

## Проверка

Файлы компилирует чекер языка: `./gradlew :owl:owlJar`, затем `java -jar owl/build/cli/owl.jar check owl-voice-bar/widgets/*.owl owl-voice-bar/panels/*.owl`. На телефоне — `owl-check <файл>`.
