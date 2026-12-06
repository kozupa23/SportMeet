# sportmeet-group

## Účel modulu

`sportmeet-group` vlastní sportovní skupiny, členství uživatelů v nich a historii změn skupin. Aktuálně zajišťuje založení skupiny přihlášeným uživatelem, který se stává jejím jediným aktivním vlastníkem (`OWNER`), zobrazení detailu skupiny v rozsahu, který přihlášenému uživateli dovoluje jeho členství, a úpravu názvu, popisu a viditelnosti skupiny vlastníkem včetně zápisu historie.

Modul obsahuje pravidla a data související se skupinami. Identitu přihlášeného uživatele a zobrazovaná jména členů získává výhradně přes veřejný kontrakt `cz.osu.sportmeet.user.api.lookup.UserLookupFacade` modulu `sportmeet-user`; do jeho interních balíčků nesahá. Konfiguraci Spring Security, HTTP session a CSRF spravuje `sportmeet-app`.

## Struktura a vrstvy

Základní package: `cz.osu.sportmeet.group`.

```text
src/
├── main/java/cz/osu/sportmeet/group/
│   ├── api/                         # REST controller, mapování chyb a DTO
│   │   └── dto/                     # HTTP request/response modely
│   ├── application/                 # Use casy, fasáda a její implementace
│   │   ├── dto/                     # Aplikační vstupy a výstupy
│   │   ├── exception/               # Aplikační výjimky
│   │   └── validation/              # Validace a normalizace údajů skupiny
│   ├── domain/                      # Viditelnost skupiny, role a stavy členství
│   │   └── event/                   # Události změn skupiny
│   └── persistence/                 # JPA model a databázový přístup
│       ├── entity/                  # Group, Membership, GroupHistory
│       ├── repository/              # Spring Data repository
│       └── schema/                  # Názvy databázových objektů
└── test/java/.../group/             # Unit testy aplikační vrstvy a entit
```

| Vrstva | Odpovědnost |
|---|---|
| `api` | Přijetí HTTP požadavku, validace DTO, převod odpovědi, HTTP chyby |
| `application` | Koordinace use casů, transakce, kontrola přístupu, validace a normalizace, práce s repository |
| `domain` | Viditelnost skupiny, role členů, životní cyklus členství a události změn skupiny |
| `persistence` | JPA entity `Group`, `Membership` a `GroupHistory`, repository a názvy tabulek/sloupců |

JPA entita `Group` obsahuje i chování pro změnu názvu, popisu a viditelnosti a publikaci doménových událostí, stejně jako `User` v modulu `sportmeet-user`. Rozdělení balíčků tedy neznamená, že doménová logika musí být pouze v `domain/`.

Skupina (`Group`) a členství (`Membership`) jsou samostatné entity. Členství odkazuje na skupinu i uživatele pomocí ID, nikoliv JPA vazbou na interní entitu `User`. Technická platnost (`valid`) je nezávislá na viditelnosti skupiny (`PUBLIC`, `PRIVATE`) i stavu členství (`ACTIVE`, `ENDED`). Role člena jsou `OWNER`, `SECONDARY_OWNER` a `MEMBER`; při založení skupiny vzniká aktivní členství zakladatele s rolí `OWNER`. *Aktuální* členství je `ACTIVE` a technicky platné; ukončená nebo zneplatněná členství jsou jen historie.

## REST API

| Metoda | Endpoint | Účel |
|---|---|---|
| `POST` | `/api/v1/groups` | Založení nové skupiny přihlášeným uživatelem |
| `GET` | `/api/v1/groups/{id}` | Detail skupiny v rozsahu podle členství přihlášeného uživatele |
| `PATCH` | `/api/v1/groups/{id}` | Úprava názvu, popisu a viditelnosti skupiny (jen `OWNER`) |

Všechny endpointy vyžadují přihlášení (session cookie `SESSION`), `POST` a `PATCH` navíc CSRF token. Přihlášení, odhlášení a získání CSRF tokenu zajišťuje `sportmeet-app`, nikoliv tento modul.

Vlastník skupiny se **nikdy nebere z těla požadavku** – vždy pochází z autentizované session. Odpověď na založení obsahuje pouze `id`, `name`, `description` a `visibility`.

Detail skupiny vidí aktuální členové celý: včetně své role (`myRole`) a seznamu aktuálních členů. Nečlen vidí jen základní údaje veřejné skupiny (`myRole` a `members` jsou `null`). Soukromá skupina, do které uživatel nepatří, zneplatněná i neexistující skupina vrací stejné `404`, takže nečlen nezjistí, že soukromá skupina existuje. Seznam členů neobsahuje loginy ani e-maily. Detail vrací i aktuální `version` skupiny, kterou klient posílá zpět při úpravě.

Skupinu smí upravit jen její `OWNER`. Ostatní členové i nečlen veřejné skupiny dostanou `403`, nečlen soukromé skupiny `404` (stejně jako u detailu). Tělo úpravy musí obsahovat `version` z detailu. Pokud se skupina mezitím změnila, vrací `409` a novější data se nepřepíší.

Detail požadavků, odpovědí a stavových kódů je v [dokumentaci REST API](../docs/REST_API.md).

## Hlavní komponenty

- `GroupController` – HTTP endpointy `/api/v1/groups`; přebírá přihlášeného uživatele z `Principal`.
- `GroupExceptionHandler` – převod chyb na `ProblemDetail`, platí pouze pro `GroupController`.
- `GroupFacade` / `GroupFacadeImpl` – use casy založení, detailu a úpravy skupiny, transakce a koordinace ostatních komponent.
- `GroupAccess` – zjistí ID přihlášeného aktivního uživatele, jeho aktuální roli ve skupině a zda skupinu vůbec smí vidět (`visibleRole`); o tom, co role smí, rozhodují jednotlivé use casy.
- `GroupValidator` – ořezání a validace názvu a popisu, výchozí viditelnost.
- `GroupHistoryRecorder` – zapisuje každou změněnou vlastnost skupiny do `T_GROUP_HISTORY` ve stejné transakci jako změnu.
- `InactiveUserException` – přihlášený uživatel již nemá aktivní účet.
- `GroupNotFoundException` – skupina neexistuje, je zneplatněná nebo je soukromá a uživatel v ní není (záměrně nerozlišeno).
- `GroupAccessDeniedException` – uživatel skupinu vidí, ale nemá pro operaci potřebnou roli.
- `ConcurrentGroupModificationException` – úprava vychází ze zastaralé `version` nebo narazila na souběžnou změnu.
- `Group`, `Membership` – JPA entity; tovární metody `Group.create()` a `Membership.owner()` vytvářejí platný počáteční stav, metody `Group.changeName()`/`changeDescription()`/`changeVisibility()` při skutečné změně vyvolají `GroupAttributeChanged`.
- `GroupHistory`, `GroupHistoryAttribute` – záznam historie a výčet sledovaných vlastností; tabulka je připravená i na změny členství z dalších story (`MEMBER_USER_ID`).
- `GroupVisibility`, `MembershipRole`, `MembershipStatus` – doménové výčty; pořadí konstant `MembershipRole` (od nejvyšší role) určuje řazení členů.

## Závislosti a hranice

- Závisí na `sportmeet-common` (`InvalidInputException`, `TextInput`, `DataInfo`, `MainDatabaseEntity`).
- Závisí na `sportmeet-user`, ale smí používat pouze veřejný kontrakt `cz.osu.sportmeet.user.api`; aktuálně `UserLookupFacade.findActiveUserId(login)` a `UserLookupFacade.findUserSummaries(ids)`.
- Je používán modulem `sportmeet-app`, který ho sestavuje do spustitelné aplikace.
- Ostatní moduly nesmí přistupovat k balíčkům `group.application`, `group.domain` ani `group.persistence`. Pravidlo hlídá ArchUnit test `ArchitectureTest` v `sportmeet-app`.
- Ukládání skupin, členství a historie skupin patří tomuto modulu; SQL schéma je verzováno Flyway migracemi v `sportmeet-app`. PostgreSQL částečné unikátní indexy omezují aktivní členství uživatele ve skupině na jedno a aktivního hlavního vlastníka na nejvýše jednoho; testovací H2 tyto indexy nevytváří.
- Samotný modul se nespouští nezávisle.

## Testování

Modul obsahuje unit testy pro fasádu, validátor, zapisovač historie a entity `Group` a `Membership`. HTTP a databázové integrační testy v `sportmeet-app` ověřují založení skupiny, detail skupiny pro různé role a viditelnosti, úpravu skupiny včetně oprávnění, zastaralé `version` a zápisu historie, přihlášení, CSRF, rollback transakce a databázová omezení.

```bash
./mvnw -pl sportmeet-group -am test
```

Příznak `-am` sestaví i závislé Maven moduly. Na Windows použijte `mvnw.cmd`.

## Rozsah aktuální implementace

Je implementováno založení skupiny, při kterém lze zvolit `PUBLIC` nebo `PRIVATE` (výchozí), detail skupiny a úprava názvu, popisu a viditelnosti vlastníkem. Zrušení skupiny, správa členů ani zobrazení historie přes API zatím nejsou k dispozici.

## Průchod požadavku od REST API do databáze

### Založení skupiny (`POST /api/v1/groups`)

```text
HTTP POST /api/v1/groups (JSON + CSRF)
  → Spring Security ověří session a CSRF token
  → GroupController.createGroup() (Principal.getName())
  → CreateGroupRequest (Jakarta Bean Validation: name není prázdný; neznámá pole → 400)
  → CreateGroupInput (aplikační DTO)
  → GroupFacade / GroupFacadeImpl.createGroup()  [@Transactional]
  → GroupAccess.activeUserId() → UserLookupFacade.findActiveUserId() (přihlášený uživatel musí být platný a ACTIVE)
  → GroupValidator.normalizeName()/normalizeDescription()/resolveVisibility()
  → Group.create() (valid = true, autor = zakladatel)
  → GroupRepository.save() (Spring Data JPA / Hibernate)
  → PostgreSQL: T_GROUP
  → Membership.owner() (role OWNER, stav ACTIVE)
  → MembershipRepository.save()
  → PostgreSQL: T_GROUP_MEMBERSHIP (stejná transakce)
  → CreatedGroup → GroupResponse
  → HTTP 201 Created + Location: /api/v1/groups/{id}
```

Controller zpracovává pouze HTTP kontrakt; kontrola uživatele, validace a založení skupiny jsou v aplikační vrstvě. Entity `Group` a `Membership` zůstávají interní, klient dostává `GroupResponse`.

Název skupiny se ořízne, nesmí obsahovat řídicí znaky, musí mít aspoň jeden viditelný znak a nejvýše 100 znaků. Popis se také ořízne a smí mít nejvýše 2000 znaků; řídicí znaky kromě konců řádků a tabulátorů odmítne a popis bez viditelného znaku uloží jako `null`. Neuvedená viditelnost se uloží jako `PRIVATE`. Neznámá pole v těle požadavku (např. `ownerId` nebo překlep `visiblity`) vrací `400`, aby klient nepředpokládal, že se použila. V aplikační vrstvě se ověřuje aktivní účet před validací údajů, takže uživatel zablokovaný po přihlášení nemůže skupinu založit.

Skupina a členství vlastníka se ukládají atomicky. Pokud selže uložení členství, transakce zruší i skupinu, takže nevznikne skupina bez vlastníka.

### Detail skupiny (`GET /api/v1/groups/{id}`)

```text
HTTP GET /api/v1/groups/{id}
  → Spring Security ověří session
  → GroupController.getGroup() (Principal.getName(); nečíselné id → 400)
  → GroupFacade / GroupFacadeImpl.getGroup()  [@Transactional(readOnly = true)]
  → GroupAccess.activeUserId() (neaktivní účet → 403)
  → GroupRepository.findByIdAndValidTrue() (neexistující nebo zneplatněná skupina → 404)
  → GroupAccess.visibleRole() → MembershipRepository.findCurrentMembership()
  → člen:   MembershipRepository.findCurrentMembers()
            → UserLookupFacade.findUserSummaries() (jména všech členů jedním dotazem)
            → řazení podle role, pak jména (česká collation), pak ID
  → nečlen: veřejná skupina → jen základní údaje; soukromá → 404 (stejné jako neexistující)
  → GroupDetail → GroupDetailResponse (včetně version)
  → HTTP 200 OK
```

### Úprava skupiny a historie (`PATCH /api/v1/groups/{id}`)

```text
HTTP PATCH /api/v1/groups/{id} (JSON + CSRF)
  → Spring Security ověří session a CSRF token
  → GroupController.updateGroup() (Principal.getName(); nečíselné id → 400)
  → UpdateGroupRequest (Jakarta Bean Validation: version je povinná; neznámá pole → 400)
  → UpdateGroupInput (aplikační DTO)
  → GroupFacade / GroupFacadeImpl.updateGroup()  [@Transactional]
  → GroupAccess.activeUserId() (neaktivní účet → 403)
  → GroupRepository.findByIdAndValidTrue() (neexistující nebo zneplatněná skupina → 404)
  → GroupAccess.visibleRole() (nečlen soukromé skupiny → 404; jiná role než OWNER → 403)
  → kontrola, že přišla aspoň jedna vlastnost, a GroupValidator.normalizeName()/normalizeDescription() → 400
  → porovnání version z požadavku s aktuální → 409
  → Group.changeName()/changeDescription()/changeVisibility() (při skutečné změně vzniká GroupAttributeChanged)
  → jen pokud se něco změnilo: GroupRepository.saveAndFlush() → JPA @DomainEvents
      → UPDATE T_GROUP (version + 1; souběžná změna stejného řádku → 409)
      → GroupAttributeChanged → GroupHistoryRecorder.on() [MANDATORY transakce]
      → GroupHistoryRepository.save() → INSERT T_GROUP_HISTORY (jeden řádek za každou změněnou vlastnost)
  → GroupDetail → GroupDetailResponse (nová version)
  → HTTP 200 OK
```

Vynechaná vlastnost zůstává beze změny, prázdný `description` popis odstraní. Pokud klient pošle stejné hodnoty, jaké už jsou uložené, nic se neukládá, `version` se nemění a nevzniká historie.

Historie se zapisuje synchronně ve stejné databázové transakci jako změna skupiny. Při selhání transakce se neuloží ani změna, ani historie. Kontrola `version` řeší dvě situace: klient upravuje skupinu podle starého detailu (porovnání s aktuální `version` před změnou) a dvě úpravy běží ve stejný okamžik (`@Version` na entitě `Group` při `UPDATE`).

## Sekvenční diagramy

Diagramy ukazují typický průchod požadavku přes vrstvy modulu. Jsou záměrně zjednodušené: neobsahují každé mapování DTO ani chybové větve. Autentizační filtr a konfigurace Spring Security jsou součástí `sportmeet-app`.

### Založení skupiny

```mermaid
sequenceDiagram
    autonumber
    actor Klient as Přihlášený klient
    participant Security as Spring Security
    participant Controller as GroupController
    participant Facade as GroupFacadeImpl
    participant Lookup as UserLookupFacade (sportmeet-user)
    participant Validator as GroupValidator
    participant GroupRepo as GroupRepository
    participant MemberRepo as MembershipRepository
    participant DB as PostgreSQL

    Klient->>Security: POST /api/v1/groups (JSON + CSRF)
    Security->>Controller: Autentizovaný request / Principal
    Controller->>Controller: Validace request DTO
    Controller->>Facade: createGroup(login, CreateGroupInput)
    activate Facade
    Facade->>Lookup: findActiveUserId(login)
    Lookup-->>Facade: ID aktivního uživatele
    Facade->>Validator: normalizace názvu, popisu a viditelnosti
    Validator-->>Facade: normalizované údaje
    Facade->>Facade: Group.create(...)
    Facade->>GroupRepo: save(group)
    GroupRepo->>DB: INSERT T_GROUP
    DB-->>GroupRepo: group s ID
    GroupRepo-->>Facade: Group
    Facade->>Facade: Membership.owner(groupId, userId, ...)
    Facade->>MemberRepo: save(membership)
    MemberRepo->>DB: INSERT T_GROUP_MEMBERSHIP
    MemberRepo-->>Facade: Membership
    Facade-->>Controller: CreatedGroup
    deactivate Facade
    Controller-->>Klient: 201 Created + Location + GroupResponse
    Note over Facade,DB: Skupina i členství vlastníka jsou součástí jedné transakce
```

### Úprava skupiny a zápis historie

```mermaid
sequenceDiagram
    autonumber
    actor Klient as Vlastník skupiny
    participant Security as Spring Security
    participant Controller as GroupController
    participant Facade as GroupFacadeImpl
    participant Access as GroupAccess
    participant GroupRepo as GroupRepository
    participant Group as Group (JPA entita)
    participant Recorder as GroupHistoryRecorder
    participant History as GroupHistoryRepository
    participant DB as PostgreSQL

    Klient->>Security: PATCH /api/v1/groups/{id} (JSON + CSRF)
    Security->>Controller: Autentizovaný request / Principal
    Controller->>Facade: updateGroup(login, id, UpdateGroupInput)
    activate Facade
    Facade->>Access: activeUserId(login)
    Access-->>Facade: ID aktivního uživatele
    Facade->>GroupRepo: findByIdAndValidTrue(id)
    GroupRepo->>DB: SELECT T_GROUP
    GroupRepo-->>Facade: Group
    Facade->>Access: visibleRole(group, userId)
    Access-->>Facade: OWNER
    Facade->>Facade: validace údajů a porovnání version
    Facade->>Group: changeName(...) / changeDescription(...) / changeVisibility(...)
    Note over Group: Při skutečné změně vzniká GroupAttributeChanged
    Facade->>GroupRepo: saveAndFlush(group)
    GroupRepo->>DB: UPDATE T_GROUP (version)
    Note over GroupRepo,Recorder: JPA @DomainEvents vyvolá handler ve stejné transakci
    GroupRepo->>Recorder: GroupAttributeChanged
    Recorder->>History: save(GroupHistory)
    History->>DB: INSERT T_GROUP_HISTORY
    GroupRepo-->>Facade: aktualizovaná Group
    Facade-->>Controller: GroupDetail
    deactivate Facade
    Controller-->>Klient: 200 OK (GroupDetailResponse)
    Note over Facade,DB: Změna skupiny i historie jsou součástí jedné transakce
```

## Kde se dokumentuje veřejné API

Aktuální přehled všech backendových endpointů, typů parametrů, odpovědí a chyb je v [`docs/REST_API.md`](../docs/REST_API.md). Strojově čitelný kontrakt pro FE nástroje a API testování je v [`docs/openapi.yaml`](../docs/openapi.yaml). Při změně endpointu, DTO, autorizace nebo stavového kódu aktualizujte obě dokumentace v témže PR.
