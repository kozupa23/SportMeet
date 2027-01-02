# sportmeet-event

## Účel modulu

`sportmeet-event` spravuje sportovní akce jednotlivých skupin. Aktuální implementace pokrývá založení **jednorázové akce** oprávněným členem platné skupiny (US-05-01). Každá akce reprezentuje jedno konkrétní konání s vlastním začátkem, koncem a uzávěrkou přihlašování.

Modul vlastní ukládání a pravidla akcí i účasti na nich. Oprávnění a stav členství zjišťuje pouze prostřednictvím veřejného
kontraktu modulu `sportmeet-group`; nepoužívá jeho interní JPA entity ani repository. Autentizaci session a kontrolu CSRF zajišťuje
`sportmeet-app`.

Ostatním modulům nabízí kontrakt `cz.osu.sportmeet.event.api.access.EventLookupFacade`: `findValidEvent(groupId, eventId)` vrátí ID a název (`EventSummary`) platné akce dané skupiny, jinak nic. Stav akce nerozhoduje a volání nic nezapisuje. Oprávnění neověřuje, to je věc volajícího; dnes ho používá `sportmeet-discussion`.

Druhým kontraktem je událost `cz.osu.sportmeet.event.api.lifecycle.EventCreated` (ID akce, ID autora, čas vzniku). `EventFacadeImpl` ji zveřejní synchronně uvnitř transakce, která akci vytváří, takže výjimka v listeneru zruší i vytvoření akce. **Každá cesta, která akci vytváří** (i budoucí opakované akce, KAN-401), ji musí zveřejnit, jinak na akci nenavážou ostatní moduly.

## Struktura a vrstvy

Základní package: `cz.osu.sportmeet.event`.

```text
src/
├── main/java/cz/osu/sportmeet/event/
│   ├── api/                        # REST controller, mapování DTO a HTTP chyb
│   │   ├── access/                 # EventLookupFacade, EventSummary (pro jiné moduly)
│   │   ├── lifecycle/              # EventCreated (událost pro jiné moduly)
│   │   └── dto/                    # CreateEventRequest, EventResponse
│   ├── application/                # EventFacade, AttendanceFacade a jejich implementace
│   │   ├── dto/                    # CreateEventInput, CreatedEvent
│   │   └── validation/             # EventValidator, AttendanceValidator
│   ├── domain/                     # EventStatus, AttendanceResponse
│   └── persistence/
│       ├── entity/                 # Event, Attendance, AttendanceId
│       ├── repository/             # EventRepository, AttendanceRepository
│       └── schema/                 # EventSchema
└── test/java/.../event/            # Unit testy fasády a validátoru
```

| Vrstva | Odpovědnost |
|---|---|
| `api` | HTTP endpoint, validace vstupního DTO, odpověď a mapování chyb na `ProblemDetail` |
| `application` | Use case založení, transakce, autorizace prostřednictvím modulu group a validace |
| `domain` | Stav akce (`PLANNED`, `CANCELLED`, `COMPLETED`) |
| `persistence` | Entita `Event`, repository a databázové názvy |

## REST API

| Metoda | Endpoint                                                  | Účel                                  |
|--------|-----------------------------------------------------------|---------------------------------------|
| `GET`  | `/api/v1/groups/{groupId}/events/{eventId}`               | Detail konkrétní akce                 |
| `POST` | `/api/v1/groups/{groupId}/events`                         | Vytvoření jednorázové akce ve skupině |
| `GET`  | `/api/v1/groups/{groupId}/events/{eventId}/attendance`    | Přehled účasti                        |
| `PUT`  | `/api/v1/groups/{groupId}/events/{eventId}/attendance/me` | Vytvoření nebo změna vlastní odpovědi |

Požadavek vyžaduje přihlášení pomocí session a platný CSRF token. `groupId` se bere z URL; autor se určí z autentizované session, nikoli z těla požadavku.

Příklad:

```http
POST /api/v1/groups/42/events
Content-Type: application/json
```

```json
{
  "title": "Florbalový trénink",
  "description": "Večerní trénink",
  "place": "Sportovní hala",
  "startsAt": "2027-01-15T18:00:00+01:00",
  "endsAt": "2027-01-15T19:30:00+01:00",
  "registrationDeadline": "2027-01-14T18:00:00+01:00",
  "capacityLimit": 20
}
```

Úspěšné vytvoření vrací `201 Created`, údaje nové akce a hlavičku `Location: /api/v1/groups/42/events/{id}`. Detail akce je dostupný na adrese z `Location`.

Chybové odpovědi:

- `400 Bad Request` – neplatná nebo chybějící vstupní data;
- `401 Unauthorized` – nepřihlášený uživatel (Spring Security);
- `403 Forbidden` – nedostatečná role nebo neaktivní účet;
- `404 Not Found` – skupina neexistuje, je neplatná nebo k ní uživatel nesmí přistupovat;
- `409 Conflict` – konflikt souběžné změny skupiny nebo členství.

Podrobný kontrakt je v [REST API dokumentaci](../docs/REST_API.md) a v [OpenAPI specifikaci](../docs/openapi.yaml).

## Pravidla vytvoření akce

- Vytvořit akci smí pouze uživatel s aktivním členstvím `OWNER` nebo `SECONDARY_OWNER` v platné skupině.
- `title` a `place` jsou povinné (po odstranění krajních mezer nesmí být prázdné); maximálně 150 a 255 znaků.
- `description` je volitelný, maximálně 2 000 znaků; prázdný text se normalizuje na `null`.
- `startsAt`, `endsAt` a `registrationDeadline` jsou povinné hodnoty `OffsetDateTime`.
- V okamžiku vytvoření musí platit `now < registrationDeadline < startsAt < endsAt`.
- `capacityLimit` je volitelné: `null` znamená neomezenou kapacitu, jinak musí být kladné.
- Nová akce vzniká ve stavu `PLANNED` s `valid = true`. Autor ani skupina se při vytvoření nepřebírají z JSON těla.
- **Autor se automaticky nestává účastníkem.** Vytvoření akce nezakládá záznam účasti.

Aktuální čas se získává jako `OffsetDateTime.now(ZoneOffset.UTC)`; `EventFacadeImpl` ho předává validátoru jako jednu hodnotu pro celý scénář. Nepoužívá se injektovaný `Clock`. Při porovnávání `OffsetDateTime` se respektuje skutečný časový okamžik včetně offsetu.

## Hlavní komponenty

- `EventController` – REST endpoint pro vytvoření akce, převzetí identity z `Principal`.
- `EventApiMapper` – převod mezi HTTP DTO a aplikačními DTO.
- `EventExceptionHandler` – převod validačních, autorizačních a souběhových chyb na HTTP `ProblemDetail`.
- `EventFacade` / `EventFacadeImpl` – veřejný aplikační kontrakt a jeho transakční implementace.
- `EventValidator` – normalizace údajů a časová/kapacitní pravidla založení akce.
- `Event` – JPA entita s počátečním stavem, auditními údaji `DataInfo` a verzí `@Version`.
- `EventRepository` – persistence do `T_EVENT`.
- `EventLookupFacade` / `EventLookupFacadeImpl` – veřejné vyhledání platné akce skupiny pro jiné moduly.
- `EventCreated` – událost o nově vytvořené akci pro jiné moduly.
- `GroupEventAccessFacade` – veřejné rozhraní v modulu `sportmeet-group` pro ověření práva založit akci.

- `AttendanceController` – čtení účasti a uložení vlastní odpovědi.
- `AttendanceFacade` / `AttendanceFacadeImpl` – autorizace, transakce, kontrola kapacity a sestavení přehledu.
- `AttendanceValidator` – kontrola stavu akce, uzávěrky a kapacity.
- `Attendance`, `AttendanceId`, `AttendanceRepository` – persistence odpovědí do `T_ATTENDANCE`.
- `AttendanceMembershipListener` – zneplatnění účastí při ukončení členství.

## Závislosti a hranice modulů

- `sportmeet-event` závisí na `sportmeet-common` a `sportmeet-group` a `sportmeet-user`.
- Ze skupinového modulu používá pouze veřejné `cz.osu.sportmeet.group.api.access` a `cz.osu.sportmeet.group.api.lifecycle`, nikoli
  `group.application`, `group.domain` ani `group.persistence`.
- `groupId` a `authorId` se ukládají jako identifikátory (`Long`), bez JPA vazeb na interní entity jiných modulů. Referenční integritu zajišťují databázové cizí klíče.
- Založení akce je jedna transakce. `GroupEventAccessFacade` využívá protokol optimistické změny verze skupiny, aby se souběžná změna skupiny nebo členství nemohla tiše minout s autorizací akce.
- Databázové schéma přidává Flyway migrace `../sportmeet-app/src/main/resources/db/migration/V10__create_event.sql`.
- Modul se nespouští samostatně; je součástí jedné Spring Boot aplikace.

## Testování

Unit testy modulu ověřují validaci časů, normalizaci vstupu a autorizaci/uložení v aplikační fasádě včetně zveřejnění `EventCreated`. Integrační test `EventCreationHttpTest` v `sportmeet-app` pokrývá vytvoření akce vlastníkem, odmítnutí neplatných časů a zákaz vytvoření pro nečlena soukromé skupiny. Architektonická pravidla modulů jsou kontrolována v `ArchitectureTest`.

```bash
./mvnw -pl sportmeet-event -am test
./mvnw -pl sportmeet-app -am test
```

Na Windows použijte `mvnw.cmd`. Druhý příkaz spouští i integrační testy aplikace; podle konfigurace mohou vyžadovat dostupnou testovací databázi.

## Rozsah aktuální implementace

Implementováno je založení, správa účasti a detail **jednorázové sportovní akce**. Zobrazení seznamu, úpravy, zrušení a dokončení
akcí, historie změn, opakování a seskupování budou následovat v dalších inkrementech. Připravené stavové hodnoty a sloupce v
databázi neznamenají, že jsou příslušné operace již dostupné přes API.

## Detail akce (BE-05-03)

`EventFacade.getEventDetail` běží v čtecí transakci. `GroupEventAccessFacade`
ověří aktivní účet, platnou skupinu a aktivní členství (všechny tři role).
`EventRepository` načte platnou akci podle ID a skupiny, `UserLookupFacade`
vrátí bezpečné údaje původního autora i po skončení jeho členství.
REST DTO `EventDetailResponse` obsahuje také verzi a časy zrušení/dokončení.
Časy jsou v UTC, stav se neodvozuje z času. Účast se načítá samostatným endpointem.
GET nepoužívá zámek zvyšující verzi skupiny a odpověď má `Cache-Control: no-store`.
Testy detailu: `EventDetailTest` a `EventDetailHttpTest`.

## Účast na akci (UC-06)

Každý aktivní člen platné skupiny může zobrazit přehled účasti na platné akci, i když sám neodpověděl. Přehled obsahuje vlastní
odpověď a její čas, kapacitu, počet a seznam potvrzených účastníků. Z ostatních uživatelů se vrací pouze ID a zobrazované jméno;
odpovědi `NOT_GOING` se nezveřejňují.

- Odpovídat lze pouze za sebe, na akci ve stavu `PLANNED` a před uzávěrkou (nikoli přesně v okamžiku uzávěrky).
- `GOING` obsazuje jedno místo, `NOT_GOING` žádné. `capacityLimit = null` znamená neomezenou kapacitu.
- Opakování platné stejné odpovědi nemění `respondedAt`; i tehdy se kontroluje stav a uzávěrka.
- Změna odpovědi aktualizuje existující řádek. Neplatný řádek lze novou povolenou odpovědí reaktivovat.
- GET nic nezapisuje. Počet se odvozuje ze stejné množiny platných odpovědí jako seznam; profily se načítají hromadně přes
  `UserLookupFacade`. Seznam je řazen podle zobrazovaného jména a ID, bez stránkování.

### Persistence a souběh

Migrace `V12__create_attendance.sql` vytváří `T_ATTENDANCE` se složeným primárním klíčem `(EVENT_ID, USER_ID)`, odpovědí, časem
odpovědi a příznakem `VALID`. Účast je vázána na konkrétní termín, nikoli na sérii akcí.

Zápis probíhá v jedné transakci. Zamyká se aktivní účet a konkrétní akce (`PESSIMISTIC_WRITE`), kontroluje se verze skupiny a po
získání zámku akce se znovu ověřuje členství. Kapacita se kontroluje databázovým počtem platných `GOING`. Budoucí úpravy akce musí
respektovat stejný zámek a nesmí snížit kapacitu pod aktuální obsazenost.

`AttendanceMembershipListener` synchronně zpracovává `GroupMembershipEnded` v transakci ukončení členství. Budoucí platné akce ve
stavu `PLANNED` zamyká v pořadí podle ID a nastaví odpovědi odebraného člena na `valid = false`, i po uzávěrce. Probíhající, minulé,
dokončené a zrušené akce se nemění. Návrat do skupiny účast automaticky neobnovuje.

### Testování účasti

`AttendanceValidatorTest` ověřuje validační pravidla, `AttendanceHttpTest` v `sportmeet-app` základní HTTP scénář. Ověření souběhu
na PostgreSQL a měření počtu SQL dotazů zbývá doplnit. SSE, WebSocket a historie všech změn odpovědi nejsou součástí aktuální
implementace.


### Stránkované přehledy akcí

- `GET /api/v1/groups/{groupId}/events` – akce konkrétní skupiny.
- `GET /api/v1/users/me/events` – všechny dostupné akce skupin, ve kterých má přihlášený uživatel aktivní platné členství.

Oba endpointy vyžadují aktivní účet, platnou skupinu a aktivní platné členství (všechny role). Neplatné akce se nezobrazují. Stav akce se pouze čte. Bez CSRF, bez request body, `Cache-Control: no-store`.

Parametry: `page` (od 0, výchozí 0), `size` (1–100, výchozí 20), `status` (`PLANNED`, `CANCELLED`, `COMPLETED`), `from` (včetně), `to` (bez horní hranice samotné), oba časové filtry podle `startsAt` ve formátu ISO 8601 s offsetem, `attendance` (`GOING`, `NOT_GOING`, `UNANSWERED`). Filtry se kombinují pomocí AND. Výchozí řazení `startsAt ASC, id ASC`. Bez filtrů jsou zahrnuty všechny stavy a termíny.

`200` vrací standardní stránku `content`, `page`, `size`, `totalElements`, `totalPages`, i pro prázdný výsledek. Položka obsahuje `id`, `groupId`, `groupName`, `title`, `place`, `startsAt`, `endsAt`, `registrationDeadline`, `status`, `capacityLimit`, `totalGoing`, `myResponse`. `capacityLimit: null` znamená neomezenou kapacitu, `myResponse: null` znamená bez platné odpovědi. Počet zahrnuje pouze platné odpovědi GOING. Úplný detail a seznam účastníků mají vlastní endpointy.

Chyby: `400` neplatné parametry, `401` bez autentizace, `403` neaktivní účet nebo nečlen veřejné skupiny, `404` chybějící, neplatná nebo skrytá skupina (u skupinového endpointu).
