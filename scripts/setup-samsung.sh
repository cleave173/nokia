#!/usr/bin/env bash
set -euo pipefail

APP_ID="kz.nokia.shell"
ADMIN_RECEIVER="$APP_ID/.kiosk.NokiaDeviceAdminReceiver"
MAIN_ACTIVITY="$APP_ID/.MainActivity"
DEFAULT_APK="app/build/outputs/apk/debug/app-debug.apk"
RELEASE_APK="app/build/outputs/apk/release/app-release.apk"

MODE="setup"
APK_PATH=""
USE_RELEASE=false
SERIAL=""

print_usage() {
  cat <<'EOF'
Использование:
  ./scripts/setup-samsung.sh [опции]

Опции:
  --apk <путь>      Установить указанный APK (по умолчанию: app/build/outputs/apk/debug/app-debug.apk)
  --release         Установить release APK (app/build/outputs/apk/release/app-release.apk)
  --serial <id>     Указать ADB serial устройства (или переменная ANDROID_SERIAL)
  --kiosk           После настройки попытаться включить режим Device Owner (требует телефон без аккаунтов)
  --remove-kiosk    Попытаться снять ограничения киоска и открыть возврат стандартного лаунчера Samsung
  -h, --help        Показать эту справку
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --apk)
      if [[ $# -lt 2 ]]; then
        echo "Ошибка: укажите путь после --apk" >&2
        exit 1
      fi
      APK_PATH="$2"
      shift 2
      ;;
    --release)
      USE_RELEASE=true
      shift
      ;;
    --serial)
      if [[ $# -lt 2 ]]; then
        echo "Ошибка: укажите ID устройства после --serial" >&2
        exit 1
      fi
      SERIAL="$2"
      shift 2
      ;;
    --kiosk)
      MODE="kiosk"
      shift
      ;;
    --remove-kiosk)
      MODE="remove-kiosk"
      shift
      ;;
    -h|--help)
      print_usage
      exit 0
      ;;
    *)
      echo "Неизвестный параметр: $1" >&2
      print_usage >&2
      exit 1
      ;;
  esac
done

if [[ -n "$APK_PATH" && "$USE_RELEASE" == "true" ]]; then
  echo "Ошибка: нельзя одновременно указать --apk и --release." >&2
  exit 1
fi

resolve_adb() {
  if command -v adb >/dev/null 2>&1; then
    command -v adb
    return 0
  fi
  if [[ -n "${ANDROID_HOME:-}" && -x "$ANDROID_HOME/platform-tools/adb" ]]; then
    echo "$ANDROID_HOME/platform-tools/adb"
    return 0
  fi
  if [[ -x "$HOME/Library/Android/sdk/platform-tools/adb" ]]; then
    echo "$HOME/Library/Android/sdk/platform-tools/adb"
    return 0
  fi
  return 1
}

ADB_BIN="$(resolve_adb || true)"
if [[ -z "$ADB_BIN" ]]; then
  echo "Ошибка: adb не найден. Установите Android SDK Platform-Tools или добавьте adb в PATH." >&2
  exit 1
fi

adb_cmd() {
  if [[ -n "$SERIAL" ]]; then
    "$ADB_BIN" -s "$SERIAL" "$@"
  elif [[ -n "${ANDROID_SERIAL:-}" ]]; then
    "$ADB_BIN" -s "$ANDROID_SERIAL" "$@"
  else
    "$ADB_BIN" "$@"
  fi
}

check_device_connection() {
  local devices_output connected_count target_serial target_line target_state
  "$ADB_BIN" start-server >/dev/null 2>&1 || true
  devices_output="$("$ADB_BIN" devices | awk '/^List of devices attached/{found=1; next} found && NF')"

  if [[ -z "$devices_output" ]]; then
    echo "Ошибка: Android-устройство не обнаружено по ADB." >&2
    echo "Проверьте:" >&2
    echo "  1) Включена ли 'Отладка по USB' на Samsung Galaxy A07." >&2
    echo "  2) Отключена ли 'Автоблокировка (Auto Blocker)' в Настройках One UI 7." >&2
    echo "  3) Подключён ли кабель с передачей данных." >&2
    exit 1
  fi

  target_serial="${SERIAL:-${ANDROID_SERIAL:-}}"
  if [[ -n "$target_serial" ]]; then
    target_line="$(awk -v s="$target_serial" '$1 == s {print; exit}' <<<"$devices_output")"
    if [[ -z "$target_line" ]]; then
      echo "Ошибка: устройство '$target_serial' не найдено в списке adb devices:" >&2
      echo "$devices_output" >&2
      exit 1
    fi
    target_state="$(awk '{print $2}' <<<"$target_line")"
    if [[ "$target_state" == "unauthorized" ]]; then
      echo "Ошибка: устройство '$target_serial' не авторизовано (unauthorized). Подтвердите запрос отладки по USB на экране телефона." >&2
      exit 1
    fi
    if [[ "$target_state" != "device" ]]; then
      echo "Ошибка: устройство '$target_serial' находится в состоянии '$target_state' (ожидается 'device')." >&2
      exit 1
    fi
  else
    if grep -qE '[[:space:]]unauthorized([[:space:]]|$)' <<<"$devices_output"; then
      echo "Ошибка: устройство не авторизовано (unauthorized). Подтвердите запрос отладки по USB на экране телефона." >&2
      exit 1
    fi

    connected_count="$(grep -cE '[[:space:]]device$' <<<"$devices_output" || true)"
    if [[ "$connected_count" -eq 0 ]]; then
      echo "Ошибка: нет устройств в состоянии 'device':" >&2
      echo "$devices_output" >&2
      exit 1
    fi
    if [[ "$connected_count" -gt 1 ]]; then
      echo "Ошибка: подключено несколько устройств. Укажите нужное через --serial <id>:" >&2
      echo "$devices_output" >&2
      exit 1
    fi
  fi

  adb_cmd wait-for-device >/dev/null
}

grant_permission_safe() {
  local perm="$1"
  if adb_cmd shell pm grant "$APP_ID" "$perm" >/dev/null 2>&1; then
    echo "  [OK] $perm"
  else
    echo "  [SKIP] $perm (уже выдано политикой или недоступно на этой версии Android)"
  fi
}

run_remove_kiosk() {
  local model android_ver
  model="$(adb_cmd shell getprop ro.product.model | tr -d '\r')"
  android_ver="$(adb_cmd shell getprop ro.build.version.release | tr -d '\r')"
  echo "Устройство: $model (Android $android_ver)"
  echo "Снимаем киоск и открываем выбор стандартного интерфейса..."

  if adb_cmd shell dumpsys device_policy | grep -q "$APP_ID"; then
    echo "Обнаружен активный администратор/Device Owner ($APP_ID). Пробуем снять через ADB..."
    if adb_cmd shell dpm remove-active-admin "$ADMIN_RECEIVER" >/dev/null 2>&1; then
      echo "  [OK] Активный администратор устройства снят."
    else
      echo "  [INFO] Android заблокировал прямое снятие Device Owner без флага testOnly."
      echo "         Для временного выхода введите на телефоне *#9999# -> PIN -> '8. Киоск: Вкл/Пауза',"
      echo "         затем выберите '9. Настройки Android'. Полное снятие Device Owner без root требует сброса."
    fi
  else
    echo "  [INFO] Device Owner для $APP_ID не активен."
  fi

  adb_cmd shell settings put global heads_up_notifications_enabled 1 >/dev/null 2>&1 || true

  adb_cmd shell cmd role add-role-holder --user 0 android.app.role.HOME com.sec.android.app.launcher >/dev/null 2>&1 || true
  adb_cmd shell cmd role add-role-holder --user 0 android.app.role.DIALER com.samsung.android.dialer >/dev/null 2>&1 || true
  adb_cmd shell am start -a android.settings.HOME_SETTINGS >/dev/null 2>&1 || true

  echo "Готово. Если экран 'Домой' или 'Телефон' остался прежним, выберите One UI Home / Телефон на экране настроек."
}

run_setup() {
  local model android_ver sdk_int chosen_apk=""
  model="$(adb_cmd shell getprop ro.product.model | tr -d '\r')"
  android_ver="$(adb_cmd shell getprop ro.build.version.release | tr -d '\r')"
  sdk_int="$(adb_cmd shell getprop ro.build.version.sdk | tr -d '\r[:space:]')"

  if ! [[ "$sdk_int" =~ ^[0-9]+$ ]]; then
    echo "Ошибка: не удалось определить целочисленный API level устройства (получено: '${sdk_int:-пусто}')." >&2
    exit 1
  fi

  echo "Подключено устройство: $model (Android $android_ver, API $sdk_int)"

  if [[ -n "$APK_PATH" ]]; then
    chosen_apk="$APK_PATH"
  elif [[ "$USE_RELEASE" == "true" ]]; then
    if [[ ! -f "$RELEASE_APK" ]]; then
      echo "Ошибка: release APK не найден по пути: $RELEASE_APK" >&2
      echo "Сначала соберите release-версию (./gradlew assembleRelease)." >&2
      exit 1
    fi
    chosen_apk="$RELEASE_APK"
  elif [[ -f "$DEFAULT_APK" ]]; then
    chosen_apk="$DEFAULT_APK"
  fi

  if [[ -n "$chosen_apk" ]]; then
    if [[ ! -f "$chosen_apk" ]]; then
      echo "Ошибка: APK не найден по пути: $chosen_apk" >&2
      exit 1
    fi
    echo "Устанавливаем APK: $chosen_apk"
    echo "Примечание: на Samsung One UI 7 предварительно отключите 'Автоблокировка (Auto Blocker)'."
    adb_cmd install -r -d "$chosen_apk"
  else
    if adb_cmd shell pm path "$APP_ID" >/dev/null 2>&1; then
      echo "APK не указан, используем уже установленный пакет $APP_ID."
    else
      echo "Ошибка: не найден APK ($DEFAULT_APK) и пакет $APP_ID не установлен на устройстве." >&2
      echo "Сначала соберите проект (./gradlew assembleDebug или ./gradlew assembleRelease) или передайте --apk <путь>." >&2
      exit 1
    fi
  fi

  echo "Выдаём runtime-разрешения..."
  local base_perms=(
    "android.permission.READ_PHONE_STATE"
    "android.permission.CALL_PHONE"
    "android.permission.READ_CALL_LOG"
    "android.permission.WRITE_CALL_LOG"
    "android.permission.READ_CONTACTS"
    "android.permission.WRITE_CONTACTS"
    "android.permission.READ_SMS"
    "android.permission.RECEIVE_SMS"
    "android.permission.CAMERA"
  )
  for perm in "${base_perms[@]}"; do
    grant_permission_safe "$perm"
  done

  if [[ "$sdk_int" -le 28 ]]; then
    grant_permission_safe "android.permission.WRITE_EXTERNAL_STORAGE"
  fi
  if [[ "$sdk_int" -le 32 ]]; then
    grant_permission_safe "android.permission.READ_EXTERNAL_STORAGE"
  fi
  if [[ "$sdk_int" -ge 33 ]]; then
    grant_permission_safe "android.permission.POST_NOTIFICATIONS"
    grant_permission_safe "android.permission.READ_MEDIA_IMAGES"
  fi
  if [[ "$sdk_int" -ge 34 ]]; then
    grant_permission_safe "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
  fi

  echo "Настраиваем политики Android 14/15 и энергосбережение One UI..."
  if adb_cmd shell appops set "$APP_ID" USE_FULL_SCREEN_INTENT allow >/dev/null 2>&1; then
    echo "  [OK] appops USE_FULL_SCREEN_INTENT = allow"
  else
    echo "  [WARN] Не удалось задать USE_FULL_SCREEN_INTENT через appops"
  fi

  if adb_cmd shell appops set "$APP_ID" SCHEDULE_EXACT_ALARM allow >/dev/null 2>&1; then
    echo "  [OK] appops SCHEDULE_EXACT_ALARM = allow"
  else
    echo "  [WARN] Не удалось задать SCHEDULE_EXACT_ALARM через appops"
  fi

  if adb_cmd shell appops set "$APP_ID" WRITE_SETTINGS allow >/dev/null 2>&1; then
    echo "  [OK] appops WRITE_SETTINGS = allow"
  else
    echo "  [WARN] Не удалось задать WRITE_SETTINGS через appops"
  fi

  if adb_cmd shell dumpsys deviceidle whitelist +"$APP_ID" >/dev/null 2>&1; then
    echo "  [OK] Добавлен в deviceidle whitelist (Doze)"
  else
    echo "  [WARN] Не удалось добавить в deviceidle whitelist"
  fi

  if adb_cmd shell settings put global heads_up_notifications_enabled 0 >/dev/null 2>&1; then
    echo "  [OK] Отключены всплывающие баннеры (heads_up_notifications_enabled = 0)"
  else
    echo "  [WARN] Не удалось отключить всплывающие баннеры heads_up_notifications_enabled"
  fi

  echo "Назначаем роли по умолчанию (Телефон и Главный экран)..."
  adb_cmd shell cmd role add-role-holder --user 0 android.app.role.DIALER "$APP_ID" >/dev/null 2>&1 || \
    adb_cmd shell telecom set-default-dialer "$APP_ID" >/dev/null 2>&1 || true
  adb_cmd shell cmd role add-role-holder --user 0 android.app.role.HOME "$APP_ID" >/dev/null 2>&1 || true

  local dialer_holders home_holders
  dialer_holders="$(adb_cmd shell cmd role get-role-holders --user 0 android.app.role.DIALER 2>/dev/null | tr -d '\r' || true)"
  home_holders="$(adb_cmd shell cmd role get-role-holders --user 0 android.app.role.HOME 2>/dev/null | tr -d '\r' || true)"
  echo "  Текущая звонилка: ${dialer_holders:-не определена}"
  echo "  Текущий лаунчер:  ${home_holders:-не определён}"

  if [[ "$MODE" == "kiosk" ]]; then
    echo "Пробуем активировать режим Device Owner ($ADMIN_RECEIVER)..."
    if adb_cmd shell dpm set-device-owner "$ADMIN_RECEIVER"; then
      echo "  [OK] Device Owner активирован. Приложение перейдёт в Lock Task Mode при запуске."
    else
      echo "Ошибка: не удалось установить Device Owner." >&2
      echo "На Samsung/Android Device Owner устанавливается только если на телефоне нет активных аккаунтов (Google/Samsung) и лишних профилей." >&2
      echo "Без Device Owner оболочка продолжает работать как обычный лаунчер + звонилка." >&2
      exit 1
    fi
  fi

  echo "Запускаем оболочку Nokia..."
  adb_cmd shell am start -n "$MAIN_ACTIVITY" >/dev/null

  echo ""
  echo "Настройка завершена."
  echo "Секретный код администратора: *#9999# (PIN по умолчанию: 0000)."
  echo "Если One UI не переключил роль Звонилки или Главного экрана автоматически,"
  echo "наберите *#9999# и выберите пункты 4 ('Назначить звонилкой') и 5 ('Назначить главным экраном')."
}

check_device_connection

case "$MODE" in
  setup|kiosk)
    run_setup
    ;;
  remove-kiosk)
    run_remove_kiosk
    ;;
esac
