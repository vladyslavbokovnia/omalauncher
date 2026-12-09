# USB-OTG bridge, для MTKClient и подобных

Цель: запущенный в proot (Arch Linux) процесс (mtkclient) должен получить
сырой доступ к USB-устройству, подключённому к телефону через OTG, без root.

## Почему это вообще возможно без root

Android даёт немодифицированным приложениям доступ к USB-хосту только через
`UsbManager`: нужно получить разрешение пользователя (`requestPermission`),
открыть `UsbDeviceConnection` и взять из него нативный файловый дескриптор
(`connection.fileDescriptor`). Дальше это обычный fd на `/dev/bus/usb/...`,
который приложение-держатель может передать другому процессу через Unix-сокет
(`SCM_RIGHTS`, в Android API — `LocalSocket.setFileDescriptorsForSend` /
`getAncillaryFileDescriptors`).

Это именно тот механизм, которым пользуется `termux-usb` из Termux:API: сам
Termux fd не открывает, он принимает его от привилегированного приложения и
прокидывает в выполняемую команду. `libusb` (с версии 1.0.23) умеет принять
уже открытый fd вместо пути к устройству — `libusb_wrap_sys_device()`
(в Python — `usb1.USBContext().wrapSysDevice(fd)`). Поэтому ошибки, которые
были у вас в MTKClient под Termux, скорее всего не в самом принципе fd, а в
версиях `libusb`/`python-usb1`, упакованных в Termux — в Arch (pacman) они
обычно новее, так что проблема может решиться сама.

## Где это встраивается в Omalauncher

В приложении уже есть ровно такой канал телефон↔гость:
`app/src/main/assets/omalauncher.sh` пишет запрос файлом в
`$OMALAUNCHER_INBOX` (`/run/user/0/phone`), `linux/PhoneBridge.kt` его
забирает, отвечает `.ack`/`.done`. Новую команду разумно встроить в этот же
протокол, а не изобретать отдельный.

### 1. Гостевая сторона (то, что видит agent/пользователь в Arch)

```
omalauncher usb list                 # подключённые USB-устройства: vendor:product, serial
omalauncher usb open ВЕНДОР:ПРОДУКТ  # просит разрешение и держит fd открытым,
                                      # пока команда не завершится или не Ctrl-C;
                                      # печатает путь к Unix-сокету для чтения fd
```

Внутри `omalauncher usb open` — не просто ждёт ответа в `.done`, а:
1. Посылает запрос как обычно (`open` + параметры устройства).
2. Приложение создаёт `LocalServerSocket` на известном имени (или путь в
   `$inbox`, который бинд-смонтирован в proot — он уже доступен гостю).
3. Печатает путь/имя сокета и **ждёт, не завершая процесс** (fd остаётся
   открытым, пока держится соединение).
4. Небольшой Python-хелпер в госте подключается к этому сокету,
   `socket.recvmsg(..., socket.CMSG_SPACE(...))` достаёт fd (ancillary
   data, `SCM_RIGHTS` — делается чистым `socket`-модулем, без C), и дальше
   это уже обычный `os.fdopen`/`wrapSysDevice(fd)` для `usb1`.

### 2. Android-сторона — новый файл `linux/UsbBridge.kt`

- `UsbManager.deviceList` → список подключённых устройств для `usb list`.
- Для `usb open`: `UsbManager.requestPermission(device, pendingIntent)`,
  ждать `ACTION_USB_PERMISSION` броадкаст (как в официальном примере
  Android USB Host API).
- При разрешении: `connection = usbManager.openDevice(device)`,
  `fd = connection.fileDescriptor`.
- Открыть `LocalServerSocket`, на `accept()` — `LocalSocket.setFileDescriptorsForSend(arrayOf(pfd))`
  и отправить один байт-маркер (fd уезжает вместе с ним через ancillary data).
- Держать `UsbDeviceConnection` открытым, пока жив сокет/процесс гостя;
  закрыть по таймауту или по разрыву соединения.

### 3. Манифест

```xml
<uses-feature android:name="android.hardware.usb.host" android:required="false" />
<uses-permission android:name="android.permission.USB_PERMISSION" /> <!-- для < API 29, не обязательна, но не мешает -->
```
Без `android.hardware.usb.accessory` — нужен именно host-режим (телефон —
хост для внешнего MTK-устройства).

### 4. Пакет mtkclient в Arch

`mtkclient` в AUR нет штатно — скорее всего ставить через `pip` в `venv`
внутри rootfs (`pacman -S python python-pip`, затем
`pip install --break-system-packages libusb1 pyserial ...` + сам mtkclient
из git). Отдельно поставить системную `libusb` (`pacman -S libusb`), чтобы
версия была новая.

## Что нужно проверить руками (у меня нет для этого ни Android-сборки, ни телефона)

1. Что `UsbDeviceConnection.fileDescriptor` вообще даёт рабочий fd для
   bulk-transfer на вашей сборке Android (на некоторых прошивках
   урезанные вендорами политики USB мешают даже этому).
2. Что передача fd через `LocalSocket` в сокет, который виден из proot
   (он не в отдельном network/mount namespace — proot всего лишь ptrace,
   так что обычный Unix-сокет в бинд-смонтированной директории должен быть
   виден без проблем, но стоит проверить).
3. Поведение при горячем отключении устройства во время прошивки — что
   получает mtkclient, когда fd внезапно невалиден.

## Альтернатива на крайний случай

Если `wrapSysDevice`/fd-передача не взлетит на вашей прошивке, остаётся
`adb` (как в `omarchy.sh`) + `adb shell su -c ...` — но это требует root на
телефоне-хосте, что вы как раз хотели обойти. Либо чистый Termux + свежая
сборка `libusb`/`python-usb1` из исходников вместо версии из репозитория
Termux — дешевле проверить перед тем, как писать весь мост выше.
