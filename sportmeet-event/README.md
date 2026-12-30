# sportmeet-event

## Účel modulu

`sportmeet-event` spravuje sportovní akce jednotlivých skupin. Aktuální implementace pokrývá založení **jednorázové akce** oprávněným členem platné skupiny (US-05-01). Každá akce reprezentuje jedno konkrétní konání s vlastním začátkem, koncem a uzávěrkou přihlašování.

Modul vlastní ukládání a pravidla akcí. Oprávnění a stav členství zjišťuje pouze prostřednictvím veřejného kontraktu modulu `sportmeet-group`; nepoužívá jeho interní JPA entity ani repository. Autentizaci session a kontrolu CSRF zajišťuje `sportmeet-app`.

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
│   ├── application/                # EventFacade, EventFacadeImpl
│   │   ├── dto/                    # CreateEventInput, CreatedEvent
│   │   └── validation/             # EventValidator
│   ├── domain/                     # EventStatus
│   └── persistence/
│       ├── entity/                 # Event
│       ├── repository/             # EventRepository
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

| Metoda | Endpoint | Účel |
|---|---|---|
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}` | Detail konkrétní akce |
| `POST` | `/api/v1/groups/{groupId}/events` | Vytvoření jednorázové akce ve skupině |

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

## Závislosti a hranice modulů

- `sportmeet-event` závisí na `sportmeet-common` a `sportmeet-group` a `sportmeet-user`.
- Ze skupinového modulu používá pouze veřejné `cz.osu.sportmeet.group.api.access`, nikoli `group.application`, `group.domain` ani `group.persistence`.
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

Implementováno je založení a detail **jednorázové sportovní akce**. Zobrazení seznamu, úpravy, zrušení a dokončení akcí, historie změn, přihlašování účastníků, opakování a seskupování budou následovat v dalších inkrementech. Připravené stavové hodnoty a sloupce v databázi neznamenají, že jsou příslušné operace již dostupné přes API.

## Detail akce (BE-05-03)

`EventFacade.getEventDetail` běží v čtecí transakci. `GroupEventAccessFacade`
ověří aktivní účet, platnou skupinu a aktivní členství (všechny tři role).
`EventRepository` načte platnou akci podle ID a skupiny, `UserLookupFacade`
vrátí bezpečné údaje původního autora i po skončení jeho členství.
REST DTO `EventDetailResponse` obsahuje také verzi a časy zrušení/dokončení.
Časy jsou v UTC, stav se neodvozuje z času. Účast se zatím nevrací.
GET nepoužívá zámek zvyšující verzi skupiny a odpověď má `Cache-Control: no-store`.
Testy detailu: `EventDetailTest` a `EventDetailHttpTest`.
