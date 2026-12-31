# sportmeet-group

## Účel modulu

`sportmeet-group` vlastní sportovní skupiny, členství uživatelů v nich a historii změn skupin. Aktuálně zajišťuje založení skupiny přihlášeným uživatelem, který se stává jejím jediným aktivním vlastníkem (`OWNER`), zobrazení detailu skupiny v rozsahu, který přihlášenému uživateli dovoluje jeho členství, úpravu názvu, popisu a viditelnosti skupiny vlastníkem, přímé přidání registrovaného uživatele do skupiny, odebrání člena vlastníkem a přehled skupin přihlášeného uživatele („moje skupiny“). Změny skupiny, vznik i ukončení členství se zapisují do historie.

Modul obsahuje pravidla a data související se skupinami. Identitu přihlášeného uživatele a zobrazovaná jména členů získává výhradně přes veřejný kontrakt `cz.osu.sportmeet.user.api.lookup.UserLookupFacade` modulu `sportmeet-user`; do jeho interních balíčků nesahá. Konfiguraci Spring Security, HTTP session a CSRF spravuje `sportmeet-app`.

## Struktura a vrstvy

Základní package: `cz.osu.sportmeet.group`.

```text
src/
├── main/java/cz/osu/sportmeet/group/
│   ├── api/                         # REST controller, mapování chyb a DTO
│   │   ├── lifecycle/               # GroupCreated (událost pro jiné moduly)
│   │   └── dto/                     # HTTP request/response modely
│   ├── application/                 # Use casy, fasáda a její implementace
│   │   ├── dto/                     # Aplikační vstupy a výstupy
│   │   ├── exception/               # Aplikační výjimky
│   │   └── validation/              # Validace a normalizace údajů skupiny
│   ├── domain/                      # Viditelnost skupiny, role a stavy členství
│   │   └── event/                   # Události změn skupiny a členství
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
| `domain` | Viditelnost skupiny, role členů, životní cyklus členství a události změn skupiny a členství |
| `persistence` | JPA entity `Group`, `Membership` a `GroupHistory`, repository a názvy tabulek/sloupců |

JPA entity `Group` a `Membership` obsahují i chování pro změny a publikaci doménových událostí (změna vlastností skupiny, vznik členství), stejně jako `User` v modulu `sportmeet-user`. Rozdělení balíčků tedy neznamená, že doménová logika musí být pouze v `domain/`.

Skupina (`Group`) a členství (`Membership`) jsou samostatné entity. Členství odkazuje na skupinu i uživatele pomocí ID, nikoliv JPA vazbou na interní entitu `User`. Technická platnost (`valid`) je nezávislá na viditelnosti skupiny (`PUBLIC`, `PRIVATE`) i stavu členství (`ACTIVE`, `ENDED`). Role člena jsou `OWNER`, `SECONDARY_OWNER` a `MEMBER`; při založení skupiny vzniká aktivní členství zakladatele s rolí `OWNER`, přidaný uživatel dostane roli `MEMBER`. *Aktuální* členství je `ACTIVE` a technicky platné; ukončená nebo zneplatněná členství jsou jen historie.

## REST API

| Metoda | Endpoint | Účel |
|---|---|---|
| `POST` | `/api/v1/groups` | Založení nové skupiny přihlášeným uživatelem |
| `GET` | `/api/v1/groups/{id}` | Detail skupiny v rozsahu podle členství přihlášeného uživatele |
| `PATCH` | `/api/v1/groups/{id}` | Úprava názvu, popisu a viditelnosti skupiny (jen `OWNER`) |
| `POST` | `/api/v1/groups/{id}/members` | Přímé přidání registrovaného uživatele do skupiny (`OWNER`, `SECONDARY_OWNER`) |
| `DELETE` | `/api/v1/groups/{id}/members/{userId}` | Odebrání člena ze skupiny (ukončení členství; jen `OWNER` a jen role `MEMBER`) |
| `GET` | `/api/v1/users/me/groups` | Stránkovaný přehled skupin přihlášeného uživatele s jeho rolí |

Všechny endpointy vyžadují přihlášení (session cookie `SESSION`), `POST`, `PATCH` a `DELETE` navíc CSRF token. Přihlášení, odhlášení a získání CSRF tokenu zajišťuje `sportmeet-app`, nikoliv tento modul.

Vlastník skupiny se **nikdy nebere z těla požadavku** – vždy pochází z autentizované session. Odpověď na založení obsahuje pouze `id`, `name`, `description` a `visibility`.

Detail skupiny vidí aktuální členové celý: včetně své role (`myRole`) a seznamu aktuálních členů. Nečlen vidí jen základní údaje veřejné skupiny (`myRole` a `members` jsou `null`). Soukromá skupina, do které uživatel nepatří, zneplatněná i neexistující skupina vrací stejné `404`, takže nečlen nezjistí, že soukromá skupina existuje. Seznam členů neobsahuje loginy ani e-maily. Detail vrací i aktuální `version` skupiny, kterou klient posílá zpět při úpravě.

Skupinu smí upravit jen její `OWNER`. Ostatní členové i nečlen veřejné skupiny dostanou `403`, nečlen soukromé skupiny `404` (stejně jako u detailu). Tělo úpravy musí obsahovat `version` z detailu. Pokud se skupina mezitím změnila, vrací `409` a novější data se nepřepíší.

Člena přidává `OWNER` nebo `SECONDARY_OWNER` podle loginu uživatele. Přidaný uživatel musí být registrovaný a aktivní, jinak `404 User not found`. Aktuální člen nejde přidat podruhé (`409 Already a member`). Bývalý člen může být přidán znovu: vznikne nové členství a staré zůstane jako historie. Oprávnění se ověřuje dřív než login, takže uživatel bez oprávnění nezjistí, které loginy existují. Odpovědí je detail skupiny s novým členem a s `version` zvýšenou o jedna. Přidání nevyžaduje `version` od klienta, ale souběžná změna skupiny nebo jejích členů vrací `409 Group modified concurrently`.

Člena odebírá `OWNER` podle `userId` (z `members[].userId` v detailu). Členství se nemaže: přejde z `ACTIVE` na `ENDED`, dostane `ENDED_AT` a zůstane jako historie (`valid` zůstává `true`); ukončení se zapíše do historie ve stejné transakci. Pravidla „kdo smí odebrat koho“ jsou na jednom místě, v konstantě `GroupFacadeImpl.REMOVABLE_ROLES`, a zatím povolují jen `OWNER` → `MEMBER`. Ostatní kombinace (odebrání `SECONDARY_OWNER` vlastníkem a jakékoli odebírání zástupcem vlastníka) čekají na rozhodnutí týmu (D-03) a jsou zakázané; po rozhodnutí se změní jeden řádek konstanty a testy. Odebrání vlastníka je zakázané vždy: je to samostatná kontrola mimo matici, aby ji žádná úprava matice nemohla povolit, a skupina tak nikdy nezůstane bez aktivního `OWNER`. Role, která nesmí odebírat nikoho, dostane `403`, nečlen soukromé skupiny `404`. Teprve potom se hledá cíl: bez platného členství `404 Member not found`, jen ukončené `409 Membership already ended`, vlastník nebo role mimo matici `409 Member cannot be removed`. Uživatel bez oprávnění tak nezjistí, kdo je členem. Odpovědí je detail skupiny bez odebraného člena a s `version` zvýšenou o jedna. Souběh řeší stejně jako přidání člena (`409 Group modified concurrently`); dva současné pokusy odebrat téhož člena vždy skončí jedním ukončením a jedním záznamem historie.

Přehled „moje skupiny“ obsahuje platné skupiny, ve kterých má přihlášený uživatel aktuální členství, a jeho roli v každé z nich. Ukončená členství a zneplatněné skupiny v něm nejsou. Je stránkovaný (`page` od 0, `size` 1–100, výchozí 20) a seřazený podle názvu, při shodě podle ID. Endpoint leží pod `/api/v1/users/me`, protože jde o pohled na přihlášeného uživatele, ale data i logika patří tomuto modulu.

Detail požadavků, odpovědí a stavových kódů je v [dokumentaci REST API](../docs/REST_API.md).

## Hlavní komponenty

- `GroupController` – HTTP endpointy `/api/v1/groups`; přebírá přihlášeného uživatele z `Principal`.
- `CurrentUserGroupsController` – HTTP endpoint `/api/v1/users/me/groups` (moje skupiny).
- `GroupExceptionHandler` – převod chyb na `ProblemDetail`, platí pouze pro `GroupController` a `CurrentUserGroupsController`.
- `GroupFacade` / `GroupFacadeImpl` – use casy založení, detailu a úpravy skupiny, přidání a odebrání člena a přehledu mých skupin, transakce a koordinace ostatních komponent.
- `GroupAccess` – zjistí ID přihlášeného aktivního uživatele, jeho aktuální roli ve skupině a zda skupinu vůbec smí vidět (`visibleRole`); o tom, co role smí, rozhodují jednotlivé use casy.
- `GroupMembershipLookupFacade` (`api.access`) / `GroupMembershipLookupFacadeImpl` – veřejný čtecí kontrakt pro jiné moduly: `findAccessLevel(groupId, userId)` vrátí `GroupAccessLevel` `MEMBER`, `PUBLIC_NON_MEMBER`, `PRIVATE_NON_MEMBER`, nebo `UNAVAILABLE` (skupina neexistuje či je zneplatněná). Nevyhazuje výjimku, o přístupu rozhoduje volající, a nic nezapisuje (na rozdíl od `GroupEventAccessFacade` nezvyšuje `version` skupiny). Nezjišťuje, jestli je účet aktivní. Dnes ho používá `sportmeet-discussion`.
- `GroupCreated` (`api.lifecycle`) – událost o nové skupině pro jiné moduly (ID skupiny, ID zakladatele, čas vzniku). `GroupFacadeImpl` ji zveřejní synchronně uvnitř transakce, až po uložení členství vlastníka, takže výjimka v listeneru zruší i založení skupiny. **Každá cesta, která skupinu vytváří**, ji musí zveřejnit. Dnes na ni `sportmeet-discussion` zakládá diskuzi skupiny; modul skupin o diskuzích neví.
- `GroupValidator` – ořezání a validace názvu a popisu, výchozí viditelnost.
- `GroupHistoryRecorder` – zapisuje každou změněnou vlastnost skupiny (`GroupAttributeChanged`) i změnu členství (`MembershipChanged`) do `T_GROUP_HISTORY` ve stejné transakci jako změnu.
- `GroupRepository.findForMembershipChangeByIdAndValidTrue()` – načte skupinu pro změnu členství s `OPTIMISTIC_FORCE_INCREMENT`: při commitu zvýší a zkontroluje `version` skupiny, takže dvě souběžné změny členů téže skupiny nemohou projít obě. Každá operace, která mění členství, musí skupinu načíst přes tuto metodu, a to jako první načtení skupiny v transakci.
- `InactiveUserException` – přihlášený uživatel již nemá aktivní účet.
- `GroupNotFoundException` – skupina neexistuje, je zneplatněná nebo je soukromá a uživatel v ní není (záměrně nerozlišeno).
- `GroupAccessDeniedException` – uživatel skupinu vidí, ale nemá pro operaci potřebnou roli.
- `UnknownUserException` – přidávaný uživatel neexistuje nebo není aktivní (login se v odpovědi nevrací).
- `AlreadyMemberException` – přidávaný uživatel už je aktuálním členem skupiny.
- `MemberNotFoundException` – uživatel ve skupině nemá žádné platné členství (`404`).
- `MembershipAlreadyEndedException` – uživatel nemá aktuální členství, ale má ukončené (`409`).
- `MemberNotRemovableException` – odebíraný je vlastník, nebo má roli, kterou odebírající podle `REMOVABLE_ROLES` odebrat nesmí (`409`; dvě různé zprávy).
- `ConcurrentGroupModificationException` – změna vychází ze zastaralé `version` nebo narazila na souběžnou změnu skupiny či jejích členů.
- `Group`, `Membership` – JPA entity; tovární metody `Group.create()`, `Membership.owner()` a `Membership.member()` vytvářejí platný počáteční stav, metody `Group.changeName()`/`changeDescription()`/`changeVisibility()` při skutečné změně vyvolají `GroupAttributeChanged`, vznik členství vyvolá `MembershipChanged` (stav a role). `Membership.end()` ukončí aktuální členství (`ACTIVE` → `ENDED`, vyplní `ENDED_AT`) a vyvolá `MembershipChanged`; odmítne už ukončené členství, roli `OWNER` a čas ukončení před vznikem členství.
- `GroupFacadeImpl.REMOVABLE_ROLES` – matice „kdo smí odebrat koho“, dnes jen `OWNER` → `MEMBER`; role bez záznamu nesmí odebírat nikoho. Ochrana vlastníka je samostatná kontrola v `removeMember`, mimo matici.
- `GroupHistory`, `GroupHistoryAttribute` – záznam historie a výčet sledovaných vlastností; u změn členství (`MEMBERSHIP_STATUS`, `MEMBERSHIP_ROLE`) identifikuje dotčeného člena `MEMBER_USER_ID` a konkrétní období členství `MEMBERSHIP_ID` (cizí klíč na `T_GROUP_MEMBERSHIP`, migrace `V9`); `MEMBER_USER_ID` samo by nestačilo, protože člen může skupinu opustit a vstoupit znovu a každý pobyt je samostatné členství. U změn vlastností skupiny je `MEMBERSHIP_ID` prázdné, což hlídá kontrolní omezení v databázi; u změn členství ho vyžaduje aplikace. Události členství se publikují jen při `save*` přes repository, další operace se členstvím (změna role) proto musí ukládat přes repository stejně jako ukončení.
- `GroupVisibility`, `MembershipRole`, `MembershipStatus` – doménové výčty; pořadí konstant `MembershipRole` (od nejvyšší role) určuje řazení členů.

## Závislosti a hranice

- Závisí na `sportmeet-common` (`InvalidInputException`, `TextInput`, `DataInfo`, `MainDatabaseEntity`).
- Závisí na `sportmeet-user`, ale smí používat pouze veřejný kontrakt `cz.osu.sportmeet.user.api`; aktuálně `UserLookupFacade.findActiveUserId(login)` a `UserLookupFacade.findUserSummaries(ids)`.
- Je používán modulem `sportmeet-app`, který ho sestavuje do spustitelné aplikace.
- Ostatní moduly nesmí přistupovat k balíčkům `group.application`, `group.domain` ani `group.persistence`. Pravidlo hlídá ArchUnit test `ArchitectureTest` v `sportmeet-app`.
- Ukládání skupin, členství a historie skupin patří tomuto modulu; SQL schéma je verzováno Flyway migracemi v `sportmeet-app`. PostgreSQL částečné unikátní indexy omezují aktivní členství uživatele ve skupině na jedno a aktivního hlavního vlastníka na nejvýše jednoho; testovací H2 tyto indexy nevytváří.
- Samotný modul se nespouští nezávisle.

## Testování

Modul obsahuje unit testy pro fasádu, validátor, zapisovač historie, mapování chyb a entity `Group` a `Membership`. HTTP a databázové integrační testy v `sportmeet-app` ověřují založení skupiny, detail skupiny pro různé role a viditelnosti, úpravu skupiny včetně oprávnění, zastaralé `version` a zápisu historie, přidání člena včetně oprávnění, duplicit, opakovaného členství a souběžných pokusů, odebrání člena (oprávnění, ochrana vlastníka, opakované odebrání, člen jiné skupiny, ztráta přístupu odebraného, znovupřidání, souběh a atomicita se zápisem historie), přehled mých skupin včetně stránkování, přihlášení, CSRF, rollback transakce a databázová omezení.

```bash
./mvnw -pl sportmeet-group -am test
```

Příznak `-am` sestaví i závislé Maven moduly. Na Windows použijte `mvnw.cmd`.

## Rozsah aktuální implementace

Je implementováno založení skupiny, při kterém lze zvolit `PUBLIC` nebo `PRIVATE` (výchozí), detail skupiny, úprava názvu, popisu a viditelnosti vlastníkem, přímé přidání člena, odebrání člena vlastníkem a přehled mých skupin. Odebrání je zatím povolené jen pro `OWNER` → `MEMBER`; odebrání `SECONDARY_OWNER` a práva zástupce vlastníka čekají na rozhodnutí týmu (D-03). Dobrovolný odchod člena, omezená správa zneplatněné skupiny, zrušení skupiny, změna role ani zobrazení historie přes API zatím nejsou k dispozici.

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
  → Membership.owner() (role OWNER, stav ACTIVE; vzniká MembershipChanged pro stav a roli)
  → MembershipRepository.save() → JPA @DomainEvents
  → PostgreSQL: T_GROUP_MEMBERSHIP (stejná transakce)
  → MembershipChanged → GroupHistoryRecorder.on() → INSERT T_GROUP_HISTORY (MEMBERSHIP_STATUS, MEMBERSHIP_ROLE)
  → GroupCreated → listenery jiných modulů (sportmeet-discussion: INSERT T_DISCUSSION, stejná transakce)
  → CreatedGroup → GroupResponse
  → HTTP 201 Created + Location: /api/v1/groups/{id}
```

Controller zpracovává pouze HTTP kontrakt; kontrola uživatele, validace a založení skupiny jsou v aplikační vrstvě. Entity `Group` a `Membership` zůstávají interní, klient dostává `GroupResponse`.

Název skupiny se ořízne, nesmí obsahovat řídicí znaky, musí mít aspoň jeden viditelný znak a nejvýše 100 znaků. Popis se také ořízne a smí mít nejvýše 2000 znaků; řídicí znaky kromě konců řádků a tabulátorů odmítne a popis bez viditelného znaku uloží jako `null`. Neuvedená viditelnost se uloží jako `PRIVATE`. Neznámá pole v těle požadavku (např. `ownerId` nebo překlep `visiblity`) vrací `400`, aby klient nepředpokládal, že se použila. V aplikační vrstvě se ověřuje aktivní účet před validací údajů, takže uživatel zablokovaný po přihlášení nemůže skupinu založit.

Skupina, členství vlastníka, jeho záznam v historii a diskuze skupiny se ukládají atomicky. Pokud něco z toho selže, transakce zruší i skupinu, takže nevznikne skupina bez vlastníka ani bez diskuze.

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

### Přidání člena (`POST /api/v1/groups/{id}/members`)

```text
HTTP POST /api/v1/groups/{id}/members (JSON + CSRF)
  → Spring Security ověří session a CSRF token
  → GroupController.addMember() (Principal.getName(); nečíselné id → 400)
  → AddMemberRequest (Jakarta Bean Validation: login není prázdný; neznámá pole, např. role → 400)
  → AddMemberInput (aplikační DTO)
  → GroupFacade / GroupFacadeImpl.addMember()  [@Transactional]
  → GroupAccess.activeUserId() (neaktivní účet → 403)
  → GroupRepository.findForMembershipChangeByIdAndValidTrue() (OPTIMISTIC_FORCE_INCREMENT; neexistující
    nebo zneplatněná skupina → 404)
  → GroupAccess.visibleRole() (nečlen soukromé skupiny → 404; jiná role než OWNER/SECONDARY_OWNER → 403)
  → UserLookupFacade.findActiveUserId(login) (login normalizuje modul user; neexistující nebo neaktivní → 404)
  → MembershipRepository.findCurrentMembership() (už je aktuálním členem → 409 Already a member)
  → Membership.member() (role MEMBER, stav ACTIVE; vzniká MembershipChanged pro stav a roli)
  → MembershipRepository.save() → JPA @DomainEvents
      → INSERT T_GROUP_MEMBERSHIP (PostgreSQL: souběžné vložení zachytí částečný unikátní index → 409)
      → MembershipChanged → GroupHistoryRecorder.on() → INSERT T_GROUP_HISTORY (MEMBERSHIP_STATUS, MEMBERSHIP_ROLE)
  → GroupDetail → GroupDetailResponse (version + 1)
  → commit: UPDATE T_GROUP SET VERSION = VERSION + 1 (souběžná změna skupiny nebo členů → 409)
  → HTTP 201 Created (bez Location)
```

Souběh hlídají dvě vrstvy. Vynucené zvýšení `version` skupiny při commitu funguje na každé databázi (v testech na H2 je jedinou ochranou). Na PostgreSQL navíc částečný unikátní index na aktivní členství zachytí souběžné vložení stejného uživatele ještě před commitem. Oba případy klient dostane jako stejné `409 Group modified concurrently`. Konflikt zjištěný až při commitu převádí `GroupExceptionHandler` z `ConcurrencyFailureException`.

### Odebrání člena (`DELETE /api/v1/groups/{id}/members/{userId}`)

```text
HTTP DELETE /api/v1/groups/{id}/members/{userId} (CSRF, bez těla)
  → Spring Security ověří session a CSRF token
  → GroupController.removeMember() (Principal.getName(); nečíselné id nebo userId → 400)
  → GroupFacade / GroupFacadeImpl.removeMember()  [@Transactional]
  → GroupAccess.activeUserId() (neaktivní účet → 403)
  → GroupRepository.findForMembershipChangeByIdAndValidTrue() (OPTIMISTIC_FORCE_INCREMENT; neexistující
    nebo zneplatněná skupina → 404)
  → GroupAccess.visibleRole() (nečlen soukromé skupiny → 404; role mimo klíče REMOVABLE_ROLES → 403)
  → MembershipRepository.findCurrentMembership(id, userId)
      → chybí: MembershipRepository.hasEndedMembership() → ukončené 409 Membership already ended, jinak 404 Member not found
  → cíl OWNER → 409 The group owner cannot be removed.; role cíle mimo REMOVABLE_ROLES → 409 Members with this role cannot be removed.
  → Membership.end() (ACTIVE → ENDED, ENDED_AT; vzniká MembershipChanged)
  → MembershipRepository.save() → JPA @DomainEvents
      → UPDATE T_GROUP_MEMBERSHIP (STATUS, ENDED_AT; @Version na členství)
      → MembershipChanged → GroupHistoryRecorder.on() → INSERT T_GROUP_HISTORY (MEMBERSHIP_STATUS ACTIVE → ENDED, MEMBERSHIP_ID, MEMBER_USER_ID = odebraný, CHANGED_BY = odebírající)
  → GroupDetail → GroupDetailResponse (bez odebraného, version + 1)
  → commit: UPDATE T_GROUP SET VERSION = VERSION + 1 (souběžná změna skupiny nebo členů → 409)
  → HTTP 200 OK
```

Skupina se načítá jako první v transakci přes `findForMembershipChangeByIdAndValidTrue()`, takže souběh funguje stejně jako při přidání: ze dvou současných změn členů téže skupiny jedna skončí `409 Group modified concurrently`. Přijde-li druhý pokus o odebrání téhož člena až po commitu prvního, vidí ukončené členství a dostane `409 Membership already ended`. Ukončení a záznam historie se ukládají atomicky; pokud selže zápis historie, členství zůstane `ACTIVE`.

### Dopady ukončení členství

Oprávnění plynoucí z členství se vyhodnocuje z aktuálního členství v databázi při každém požadavku (`GroupAccess`, `MembershipRepository`); nic se necachuje a neexistují žádné realtime kanály. Odebraný uživatel proto okamžitě ztrácí přístup, i když zůstává přihlášený: soukromá skupina mu vrací `404`, u veřejné vidí jen základní údaje a skupina mizí z přehledu „moje skupiny“. Jeho účet, session ani členství v jiných skupinách se nemění. Kód se kvůli tomu neměnil, chování pokrývají testy.

Budoucí moduly (akce, diskuze, notifikace a dobrovolný odchod LEAVE) musí aktuální členství ověřovat přes veřejný kontrakt v `group.api.access` (uvnitř modulu `GroupAccess`), ne vlastní kopií dat. Čtení diskuzí i zápis do nich to tak dělá přes `GroupMembershipLookupFacade`. Dopady odebrání člena na ně (například na organizované akce, účast, diskuzní příspěvky a notifikace) se schvalují v use casech těchto modulů; tato story je neimplementuje.

### Moje skupiny (`GET /api/v1/users/me/groups`)

```text
HTTP GET /api/v1/users/me/groups?page=0&size=20
  → Spring Security ověří session
  → CurrentUserGroupsController.listMyGroups() (Principal.getName(); nečíselné page/size → 400)
  → GroupFacade / GroupFacadeImpl.listMyGroups()  [@Transactional(readOnly = true)]
  → kontrola stránkování (page ≥ 0, size 1–100, page * size se vejde do int) → 400
  → GroupAccess.activeUserId() (neaktivní účet → 403)
  → MembershipRepository.findCurrentMembershipsOfUser() (aktuální členství → mapa skupina → role)
  → bez členství: prázdná stránka bez dalšího dotazu
  → GroupRepository.findByIdInAndValidTrue(ids, page; řazení name, id)
  → MyGroup → MyGroupResponse → PageResponse
  → HTTP 200 OK
```

Stránkování ověřuje před kontrolou účtu stejně jako historie uživatele. Řazení podle názvu provádí databáze podle své collation, takže nemusí přesně odpovídat české abecedě (např. „Ch“).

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
    Facade->>Facade: zveřejní GroupCreated (diskuze vznikne ve stejné transakci)
    Facade-->>Controller: CreatedGroup
    deactivate Facade
    Controller-->>Klient: 201 Created + Location + GroupResponse
    Note over Facade,DB: Skupina, členství vlastníka i diskuze jsou součástí jedné transakce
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
