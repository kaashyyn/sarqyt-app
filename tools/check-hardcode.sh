#!/usr/bin/env bash
# Проверка на хардкоды в исходниках приложения.
#
# Gitleaks (задача `secrets` в CI) ищет утёкшие ключи по всей истории.
# Этот скрипт строже и уже: в коде, который едет в сервер, сайт и
# приложения, не должно быть ни секретов, ни настроек конкретной среды —
# Client ID, адресов серверов, личных почт. Они живут в .env на проде,
# в переменных CI и в local.properties / настройках сборки Xcode.
#
# Тесты не проверяются: в них нарочно лежат поддельные значения.
# Осознанное исключение — пометка `hardcode-ok: <почему>` в той же строке;
# пометка без причины не считается.
#
# Запуск: ./tools/check-hardcode.sh   (код выхода 1 — есть находки)
set -uo pipefail
cd "$(dirname "$0")/.."
git rev-parse --is-inside-work-tree >/dev/null || { echo "Запускать внутри git-репозитория" >&2; exit 2; }

# Только боевой код; тестовые наборы исходников не входят.
ROOTS=()
for d in server/src/main core/src/commonMain core/src/jvmMain shared/src/commonMain \
         shared/src/androidMain shared/src/iosMain webApp/src/jsMain/kotlin \
         androidApp/src/main partnerAndroidApp/src/main iosApp/iosApp partnerIosApp/iosApp; do
    [[ -d "$d" ]] && ROOTS+=("$d")
done
EXTS=(kt kts swift java xml json conf yml properties)
# Пути вида каталог/**/*.kt для git grep.
PATHSPECS=()
for d in "${ROOTS[@]}"; do for e in "${EXTS[@]}"; do PATHSPECS+=("$d/**/*.$e"); done; done

found=0
check() {
    local title="$1" pattern="$2" exclude="${3:-}"
    local hits
    # git grep: отслеживаемые и новые файлы, но не то, что в .gitignore
    # (firebase.xml, local.properties) — в git оно не попадёт.
    local rc=0
    hits=$(git grep -nIE --untracked -e "$pattern" -- "${PATHSPECS[@]}") || rc=$?
    # 0 — нашлось, 1 — пусто, больше — сама проверка не сработала:
    # молча пройти нельзя.
    if (( rc > 1 )); then echo "✗ git grep не сработал (код $rc) на проверке «${title}»" >&2; exit 2; fi
    hits=$(grep -vE 'hardcode-ok: *[^ ]' <<<"$hits" || true)
    if [[ -n "$exclude" && -n "$hits" ]]; then
        hits=$(grep -vE "$exclude" <<<"$hits" || true)
    fi
    if [[ -n "$hits" ]]; then
        echo "✗ $title"
        sed 's/^/    /' <<<"$hits"
        found=1
    fi
}

check "Client ID Google в коде (место ему — GOOGLE_CLIENT_IDS / настройки сборки)" \
      '[0-9]{6,}-[a-z0-9]{20,}\.apps\.googleusercontent\.com'
check "Ключ Google API" 'AIza[0-9A-Za-z_-]{35}'
check "Ключ Resend" '\bre_[A-Za-z0-9]{16,}_[A-Za-z0-9]{8,}'
check "Токен Telegram-бота" '\b[0-9]{8,10}:AA[A-Za-z0-9_-]{30,}'
check "Закрытый ключ" '-----BEGIN [A-Z ]*PRIVATE KEY-----'
check "Ключ AWS / Yandex Cloud" '\b(AKIA[0-9A-Z]{16}|YCAJ[0-9A-Za-z_-]{20,}|AQVN[0-9A-Za-z_-]{30,})'
check "JWT в коде" '\beyJ[A-Za-z0-9_-]{10,}\.eyJ[A-Za-z0-9_-]{10,}\.'
# Пароль/секрет/токен, присвоенный строкой из 8+ символов. Пустые строки,
# имена переменных окружения и подписи в интерфейсе не в счёт.
check "Секрет строкой в коде" \
      '([Pp]ass(word|wd)|PASS(WORD|WD)|[Ss]ecret|SECRET|[Aa]pi[_-]?[Kk]ey|API_?KEY|[Aa]ccess[_-]?[Tt]oken|[Pp]rivate[_-]?[Kk]ey)[A-Za-z_]*"?[[:space:]]*[:=][[:space:]]*"[^"$ ]{8,}"' \
      '"[A-Z][A-Z0-9_]+"|Text\(|label|placeholder|hint|title|R\.string'
# Публичные IP-адреса. Локальные, частные и адрес эмулятора Android можно.
# Отдельно стоящие четыре числа через точку: пути SVG («.32-.59.96») и
# OID («1.3.6.1.5…») так не совпадают.
check "IP-адрес сервера в коде (место ему — DNS / .env)" \
      '(^|[^0-9.a-zA-Z-])([0-9]{1,3}\.){3}[0-9]{1,3}([^0-9.a-zA-Z]|$)' \
      '\b(127\.0\.0\.1|0\.0\.0\.0|10\.0\.2\.2|10\.[0-9]+\.[0-9]+\.[0-9]+|192\.168\.[0-9]+\.[0-9]+|172\.(1[6-9]|2[0-9]|3[01])\.[0-9]+\.[0-9]+|255\.255\.[0-9]+\.[0-9]+)\b|version|Version|[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+-|ld\+json|xmlns|schemas'
check "Личная почта в коде" \
      '[A-Za-z0-9._%+-]+@(gmail|mail|yandex|inbox|list|bk|narxoz)\.(com|ru|kz)\b'

if [[ $found -eq 0 ]]; then
    echo "✓ Хардкодов не найдено (${#ROOTS[@]} каталогов)"
fi
exit $found
