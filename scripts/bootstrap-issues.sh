#!/usr/bin/env bash
#
# Създава milestones, labels и по едно issue на стъпка от HANDBOOK.md.
#
# Изисква GitHub CLI:  winget install --id GitHub.cli  &&  gh auth login
# Пуска се ВЕДНЪЖ след като репото е качено в GitHub:
#
#     bash scripts/bootstrap-issues.sh
#
# Идемпотентен е — втори пуск не прави дубликати.
# Сухо пускане (нищо не се създава):
#
#     DRY_RUN=1 bash scripts/bootstrap-issues.sh
#
set -euo pipefail

DRY_RUN="${DRY_RUN:-0}"

run() {
  if [[ "$DRY_RUN" == "1" ]]; then
    printf '  [dry-run] %s\n' "$*"
  else
    "$@" >/dev/null 2>&1 || true
  fi
}

command -v gh >/dev/null 2>&1 || {
  echo "gh не е намерен. Инсталирай GitHub CLI: winget install --id GitHub.cli" >&2
  exit 1
}

REPO="$(gh repo view --json nameWithOwner -q .nameWithOwner)"
echo "Репо: $REPO"
echo

# ---------------------------------------------------------------- labels ----

echo "Labels…"
create_label() {
  if gh label list --limit 200 --json name -q '.[].name' | grep -qx "$1"; then
    echo "  = $1"
  else
    echo "  + $1"
    run gh label create "$1" --color "$2" --description "$3"
  fi
}

create_label "step"      "0e8a16" "Планирана стъпка от наръчника"
create_label "bug"       "d73a4a" "Дефект в мърджнат код"
create_label "blocked"   "b60205" "Чака външно решение или друга стъпка"
create_label "algorithm" "5319e7" "Пипа makeup модула — по-строго ревю"
create_label "schema"    "fbca04" "Съдържа Flyway миграция"
echo

# ------------------------------------------------------------ milestones ----

echo "Milestones…"
declare -a MILESTONES=(
  "M0 Основа|Скелет, миграции, модулни граници, часовник"
  "M1 Разписание|Хора, семестър, зали, часове, демо семестър"
  "M2 Обявяване и известяване|Промени и известия в приложението"
  "M3 Имейл|Асинхронен имейл канал с проследяване"
  "M4 Алгоритъм|Ядрото на продукта — без UI"
  "M5 Фронтенд|Екраните за преподавател и студент"
  "M6 Отпускане и ръчен избор|Поведение, когато няма добър вариант"
  "M7 Полиране|Напомняния, достъпност, метрики"
)

existing_ms="$(gh api "repos/$REPO/milestones?state=all&per_page=100" -q '.[].title' 2>/dev/null || true)"
for m in "${MILESTONES[@]}"; do
  title="${m%%|*}"; desc="${m##*|}"
  if grep -qxF "$title" <<<"$existing_ms"; then
    echo "  = $title"
  else
    echo "  + $title"
    run gh api -X POST "repos/$REPO/milestones" -f "title=$title" -f "description=$desc"
  fi
done
echo

# ---------------------------------------------------------------- issues ----
# Формат:  ID|Заглавие|Milestone|допълнителни labels (със запетая, може празно)

declare -a STEPS=(
  "S0.1|Maven скелет, Application, зелен build|M0 Основа|"
  "S0.2|Flyway + Testcontainers + първи интеграционен тест|M0 Основа|schema"
  "S0.3|Spring Modulith граници + verification тест|M0 Основа|"
  "S0.4|Clock bean, часови зони, ArchUnit правила|M0 Основа|"

  "S1.1|identity: Instructor, Student, StudentGroup, GroupMembership|M1 Разписание|schema"
  "S1.2|Term + AcademicCalendar + проверка за пълно покритие|M1 Разписание|schema"
  "S1.3|Room, Building, RoomFeature, матрица на преходите|M1 Разписание|schema"
  "S1.4|RoomBooking + exclusion constraint + тест за конкурентност|M1 Разписание|schema"
  "S1.5|Course, ClassSeries, ClassSession + материализация|M1 Разписание|schema"
  "S1.6|Import на реален семестър (fixture)|M1 Разписание|"
  "S1.7|API: седмичен изглед на преподавател|M1 Разписание|"

  "S2.1|Резолюция на засегнатите студенти|M2 Обявяване и известяване|"
  "S2.2|ChangeAnnouncement + POST /api/announcements|M2 Обявяване и известяване|schema"
  "S2.3|Notification + in-app доставка в същата транзакция|M2 Обявяване и известяване|schema"
  "S2.4|Входяща кутия на студента + read tracking|M2 Обявяване и известяване|"
  "S2.5|Оттегляне в grace периода|M2 Обявяване и известяване|"

  "S3.1|Event registry + outbox dispatch|M3 Имейл|"
  "S3.2|Шаблони (HTML + текст) + GreenMail тест|M3 Имейл|"
  "S3.3|.ics с VTIMEZONE и стабилен UID|M3 Имейл|"
  "S3.4|Групиране, тихи часове, спешен байпас|M3 Имейл|"
  "S3.5|Retry, bounce handling, delivery endpoint|M3 Имейл|"
  "S3.6|Ack линк с подписан токен|M3 Имейл|"

  "S4.1|AvailabilitySnapshot записи + SnapshotLoader|M4 Алгоритъм|algorithm"
  "S4.2|Битови маски: runsOfLength + unit тестове|M4 Алгоритъм|algorithm"
  "S4.3|SlotFinder: фази 1-3, твърди ограничения H1-H8|M4 Алгоритъм|algorithm"
  "S4.4|Property тест за твърдите ограничения|M4 Алгоритъм|algorithm"
  "S4.5|CandidateScorer: S1-S8 + ScoreBreakdown|M4 Алгоритъм|algorithm"
  "S4.6|SuggestionPolicy, пресети, golden-master тестове|M4 Алгоритъм|algorithm"
  "S4.7|Филтър за разнообразие + тест за детерминизъм|M4 Алгоритъм|algorithm"
  "S4.8|Стълба за отпускане + limitingFactor / nearMisses|M4 Алгоритъм|algorithm"
  "S4.9|Персистиране на предложение, fingerprint, изтичане|M4 Алгоритъм|algorithm,schema"
  "S4.10|Транзакция за потвърждение + 409 + тест за конкурентност|M4 Алгоритъм|algorithm"

  "S5.1|Vite + TS + OpenAPI генериране в CI|M5 Фронтенд|"
  "S5.2|Скелет, автентикация, рутиране|M5 Фронтенд|"
  "S5.3|Седмичен изглед на преподавател|M5 Фронтенд|"
  "S5.4|Екран Докладвай промяна + жив брояч|M5 Фронтенд|"
  "S5.5|Екран с предложения: подредени карти|M5 Фронтенд|"
  "S5.6|Календарен overlay + свързване при hover|M5 Фронтенд|"
  "S5.7|Потвърждение + undo toast + обработка на 409|M5 Фронтенд|"
  "S5.8|Панел със статус на доставките|M5 Фронтенд|"
  "S5.9|Входяща кутия на студента (mobile-first)|M5 Фронтенд|"
  "S5.10|Разписание на студента със зачертани часове|M5 Фронтенд|"

  "S6.1|Ръчен избор + /api/feasibility|M6 Отпускане и ръчен избор|algorithm"
  "S6.2|UI за невъзможност (limitingFactor, near-misses)|M6 Отпускане и ръчен избор|"

  "S7.1|Напомняния + пре-резолюция на T-24h|M7 Полиране|"
  "S7.2|Одит на достъпността|M7 Полиране|"
  "S7.3|Бюджети за латентност в CI|M7 Полиране|"
  "S7.4|Метрики и табло|M7 Полиране|"
)

echo "Issues…"
existing_titles="$(gh issue list --state all --limit 300 --json title -q '.[].title' 2>/dev/null || true)"

for s in "${STEPS[@]}"; do
  IFS='|' read -r id title ms extra <<<"$s"
  full="$id — $title"

  if grep -qxF "$full" <<<"$existing_titles"; then
    echo "  = $full"
    continue
  fi

  labels="step"
  [[ -n "$extra" ]] && labels="step,$extra"

  body=$(cat <<EOF
Стъпка **$id** от наръчника.

Преди да започнеш, прочети (документите не са в репото — виж \`.local/\`):
- \`HANDBOOK.md\` → секцията на $id (цел, файлове, тестове, капани)
- \`design.md\` → секциите, посочени там

### Готово когато

- [ ] \`./mvnw -q verify\` минава
- [ ] Има тест, който се е провалял преди кода
- [ ] Командата за проверка от наръчника е изпълнена и изходът е видян
- [ ] Чеклистът в PR шаблона е отметнат

> Пълният критерий е в наръчника. Ако стъпката се окаже по-голяма от описаното —
> разцепи я, допиши новите стъпки в картата и отвори issues за тях (наръчник §9).
EOF
)

  echo "  + $full"
  if [[ "$DRY_RUN" == "1" ]]; then
    printf '    [dry-run] milestone=%s labels=%s\n' "$ms" "$labels"
  else
    gh issue create \
      --title "$full" \
      --body "$body" \
      --label "$labels" \
      --milestone "$ms" >/dev/null
  fi
done

echo
echo "Готово. Отвори:  gh issue list --milestone 'M0 Основа'"
