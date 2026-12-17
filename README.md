# Cazus

[![Download APK](https://img.shields.io/badge/Download-APK-1A1816?style=for-the-badge&logo=android&logoColor=white)](https://github.com/zayro72-dotcom/cazus-client/releases/latest)
[![Latest release](https://img.shields.io/github/v/release/zayro72-dotcom/cazus-client?label=release&style=for-the-badge&color=17683D)](https://github.com/zayro72-dotcom/cazus-client/releases/latest)

**Cazus** — минималистичный VPN-клиент для Android на базе [sing-box](https://github.com/SagerNet/sing-box) 1.14.9.

## Возможности

- VLESS (включая Reality), VMess, Trojan, Shadowsocks, Hysteria2, TUIC; транспорты WS, gRPC, HTTPUpgrade, HTTP.
- Пинг ключей обычным TCP-хендшейком: без запуска ядра и без перезапуска VPN.
- Двойной пинг — проверка обхода белых списков по двум настраиваемым сайтам.
- Автопереключение на рабочий ключ при обрыве связи.
- Приложения через VPN (иконки, поиск), маршрутизация доменов напрямую или через VPN.
- Подписки: ручное и автоматическое обновление, экспорт и импорт профилей, QR-экспорт ключа и импорт QR из картинки.
- Профили зашифрованы на устройстве (Android Keystore). Рекламы, аккаунтов и телеметрии нет: приложение работает локально.
- Тёмная и светлая темы (по системе или вручную), продвинутые настройки: DNS, MTU, стек TUN, IPv6, sniff, автозапуск и другое.

## Установка

1. Нажмите кнопку **Download** выше или откройте [Releases](https://github.com/zayro72-dotcom/cazus-client/releases/latest).
2. Скачайте `app-arm64-v8a-release.apk` для большинства телефонов (также есть `armeabi-v7a`, `x86_64`, `x86`).
3. Установите APK и добавьте ключ или ссылку на профиль кнопкой «+».

Требуется Android 7.0 и новее (minSdk 24).

## Сборка

Сборка идёт в GitHub Actions (`.github/workflows/build.yml`): libbox собирается из sing-box 1.14.9 под 4 архитектуры, затем тесты, APK и публикация в release `latest`.

Для постоянной подписи добавьте секреты репозитория:

- `LITE_KEYSTORE_B64` — keystore в base64;
- `LITE_KEYSTORE_PASSWORD`, `LITE_KEY_ALIAS`, `LITE_KEY_PASSWORD`.

Без секретов APK подписывается debug-ключом.

## Автор

Telegram: [@okinfa](https://t.me/okinfa)
