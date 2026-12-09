# Діаграма діяльності: подача результату матчу (`POST /api/v1/matches/submit`)

![Діаграма діяльності POST /api/v1/matches/submit](./01-matches-submit.png)

## Вихідний код PlantUML

```plantuml
@startuml 01-matches-submit
title Діаграма діяльності: подача результату матчу (POST /api/v1/matches/submit)

skinparam shadowing false
skinparam defaultFontName Arial
skinparam defaultFontSize 12
skinparam ArrowColor #444444
skinparam ActivityBackgroundColor #FFFFFF
skinparam ActivityBorderColor #555555
skinparam ActivityDiamondBackgroundColor #FFF8DC
skinparam ActivityDiamondBorderColor #8A6D00
skinparam swimlaneTitleFontStyle bold

|#E3F2FD|Client| Frontend SPA (Client)
|#E8F5E9|Analytics| match-analytics-service
|#FFF3E0|Roster| roster-service
|#F3E5F5|Rank| rank-calculator-service
|#ECEFF1|DB| analytics_db

|Client|
start
:Ініціювати подачу\nрезультату матчу;
:Надіслати запит\n""POST /api/v1/matches/submit""\n(Bearer JWT, тіло з результатами матчу);

|Analytics|
:Прийняти запит\n""MatchController.submitMatch()"";
if (Bearer токен присутній і правильний?) then ([ні])
  :Кинути помилку HTTP\n**401 Unauthorized**;
  |Client|
  :Повернути клієнту текст помилки\n**401 UNAUTHORIZED**;
  stop
else ([так])
  |Analytics|
  :Передати запит у\n""MatchApplicationService.submitMatch(cmd, token)"";
  :Запросити статус ростеру:\n""roster = rosterClient.getRoster(rosterId, token)""\nGET /api/v1/rosters/{rosterId};
endif

|Roster|
:Автентифікувати запит та перевірити токен\nJwtAuthenticationFilter\nRosterController повертає 200 OK;

|Analytics|
if (Відповідь ростеру\nотримано без помилки?) then ([ні])
  :Перехопити ""HttpClientResponseException""\nПовернути клієнту\n**400 ROSTER_NOT_FOUND** або\n**400 ROSTER_CHECK_FAILED**;
  |Client|
  :Повернути клієнту текст помилки\n**400 ROSTER_NOT_FOUND** або\n**400 ROSTER_CHECK_FAILED**;
  stop
else ([так])
  |Analytics|
  :Прочитати статус:\n""roster.status()"";
endif

if (Ростер перебуває\nу статусі ARCHIVED?) then ([так])
  :Повернути клієнту\n**409 ROSTER_ALREADY_SUBMITTED**\nПовторна подача матчу;
  |Client|
  :Повернути клієнту текст помилки\n**409 ROSTER ALREADY SUBMITTED**;
  stop
else ([ні])
  |Analytics|
endif

if (Ростер перебуває\nу статусі LOCKED?) then ([ні])
  :Повернути клієнту\n**400 ROSTER_NOT_LOCKED**;
  |Client|
  :Повернути клієнту текст помилки\n**400 ROSTER NOT LOCKED**;
  stop
else ([так])
  |Analytics|
  :Запросити розрахунок рейтингу:\n""rank = rankClient.calculateRating(request)""\n(HTTP: ""POST /internal/v1/calculate-rating"");
endif

|Rank|
:Прийняти запит\n(""RankController.calculateRating"");
if (Статистика матчу\nнекоректна?) then ([так])
  :Повернути **400 IMPOSSIBLE_MATCH_STATS**\n(або помилка валідації ""@Valid"");
  |Analytics|
  :Необроблений ""HttpClientResponseException""\n(у ""MatchApplicationService"" немає catch)\nПовернути клієнту\n**500 Internal Server Error**;
  |Client|
  :Відобразити користувачу:\nтекст помилки від сервера;
  stop
else ([ні])
  |Rank|
  :Розрахувати **deltaR** та **tierStatus**\n(""RatingPolicy"");
  :Повернути **200 OK**\n{deltaR, tierStatus};
endif

|Analytics|
:Прочитати відповідь:\n""rank.deltaR()"", ""rank.tierStatus()"";
:Сформувати доменний об'єкт:\n""match = new Match(...)"";
:Запросити архівацію ростеру:\n""rosterClient.archiveRoster(rosterId, token)""\n(HTTP: ""POST /api/v1/rosters/{id}/archive"");

|Roster|
:Виконати Roster.archive()\nПеревести ростер у статус **ARCHIVED**\nПовернути **204 No Content**;

|Analytics|
if (Архівацію\nвиконано?) then ([ні])
  :Перехопити ""HttpClientResponseException""\nПовернути клієнту\n**409 ROSTER_ALREADY_SUBMITTED** або\n**400 ROSTER_ARCHIVE_FAILED**;
  |Client|
  :Повернути клієнту текст помилки\n**409 ROSTER ALREADY SUBMITTED** або\n**400 ROSTER ARCHIVED FAILED**;
  stop
else ([так])
  |Analytics|
  :Зберегти матч і статистику гравця:\n""matchRepository.save(match)"";
endif

|DB|
:Записати рядки в таблиці ""matches"" та ""match_players""\nINSERT into matches\nINSERT into match_players;

|Analytics|
if (Транзакцію\nзафіксовано?) then ([так])
  :Повернути клієнту **200 OK**\n""MatchSubmissionResponse""\n{matchId, deltaRR, tierStatus};
  |Client|
  :Відобразити користувачу результат матчу\n(deltaRR, tierStatus)\nта оновити ростер (статус ARCHIVED);
  stop
else ([ні])
  |Analytics|
  :Виконати компенсацію:\n""rosterClient.unarchiveRoster(rosterId, token)""\n(HTTP: ""POST /api/v1/rosters/{id}/unarchive"");
  |Roster|
  :Обробити запит\nПовернути ростер зі статусу\nARCHIVED у **DRAFT**\nПовернути **204 No Content**;
  |Analytics|
  :Повернути клієнту\n**500 MATCH_PERSIST_FAILED**;
  |Client|
  :Відобразити користувачу:\n«Failed to persist match ...»;
  stop
endif

@enduml
```