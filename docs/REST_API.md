# SportMeet – REST API v1

**Base URL (lokálně):** `http://localhost:8080`; konfigurace `SERVER_PORT` ji může změnit. Produkční komunikace má probíhat přes HTTPS.

## Přehled endpointů

| Metoda | Cesta                                  | Modul                 | Přihlášení | CSRF        | Úspěch              |
|--------|----------------------------------------|-----------------------|------------|-------------|---------------------|
| GET    | `/api/v1/auth/csrf`                    | app                   | ne         | ne          | 200 JSON            |
| POST   | `/api/v1/auth/password-reset-requests` | app/user              | ne         | **ano**     | 202 bez těla        |
| POST   | `/api/v1/auth/password-reset`          | app/user              | ne         | **ano**     | 204 bez těla        |
| POST   | `/api/v1/auth/login`                   | app / Spring Security | ne         | **ano**     | 204 bez těla        |
| POST   | `/api/v1/auth/logout`                  | app / Spring Security | ano*       | **ano**     | 204 bez těla        |
| GET    | `/api/v1/auth/session`                 | app                   | ano        | ne          | 200 JSON            |
| POST   | `/api/v1/users`                        | user                  | ne         | **výjimka** | 201 JSON + Location |
| GET    | `/api/v1/users/me`                     | user                  | ano        | ne          | 200 JSON            |
| PATCH  | `/api/v1/users/me`                     | user                  | ano        | **ano**     | 200 JSON            |
| GET    | `/api/v1/users/me/history`             | user                  | ano        | ne          | 200 JSON            |
| POST   | `/api/v1/groups`                       | group                 | ano        | **ano**     | 201 JSON + Location |
| GET    | `/api/v1/groups/{id}`                  | group                 | ano        | ne          | 200 JSON            |
| PATCH  | `/api/v1/groups/{id}`                  | group                 | ano        | **ano**     | 200 JSON            |
| POST   | `/api/v1/groups/{id}/members`          | group                 | ano        | **ano**     | 201 JSON            |
| DELETE | `/api/v1/groups/{id}/members/{userId}` | group                 | ano        | **ano**     | 200 JSON            |
| GET    | `/api/v1/users/me/groups`              | group                 | ano        | ne          | 200 JSON            |
| POST | `/api/v1/groups/{id}/members` | group | ano | **ano** | 201 JSON |
| GET | `/api/v1/users/me/groups` | group | ano | ne | 200 JSON |
| GET | `/api/v1/groups/{groupId}/events/{eventId}` | event | ano | ne | 200 JSON |
| POST | `/api/v1/groups/{groupId}/events` | event | ano | **ano** | 201 JSON + Location |
| GET | `/api/v1/groups/{groupId}/events/{eventId}/discussion` | discussion | ano | ne | 200 JSON |
| GET | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | discussion | ano | ne | 200 JSON |
| GET | `/api/v1/groups/{groupId}/events/{eventId}/discussion/stream` | discussion | ano | ne | 200 `text/event-stream` |
| POST | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads` | discussion | ano | **ano** | 201 JSON + Location |
| POST | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | discussion | ano | **ano** | 201 JSON |
| POST | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments/{commentId}/replies` | discussion | ano | **ano** | 201 JSON |
| GET | `/api/v1/groups/{groupId}/discussion` | discussion | ano | ne | 200 JSON |
| GET | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments` | discussion | ano | ne | 200 JSON |
| POST | `/api/v1/groups/{groupId}/discussion/threads` | discussion | ano | **ano** | 201 JSON + Location |
| POST | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments` | discussion | ano | **ano** | 201 JSON |
| POST | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments/{commentId}/replies` | discussion | ano | **ano** | 201 JSON |


*Odhlášení je bezpečnostní operace nad aktuální session; jeho přesná odezva bez platného přihlášení závisí na zpracování Spring Security a není samostatně deklarována controllerem. Pro FE doporučujeme volat ho z přihlášeného stavu.*

## Společné konvence

- **Autentizace:** session cookie `SESSION` (Spring Session JDBC). Prohlížeč musí zachovat cookie mezi požadavky. Na frontendu typicky `fetch(url, { credentials: 'include' })`; při jiné origin konfiguraci je nutné správně nastavit CORS a cookie policy. Backend sám teď CORS explicitně nenastavuje.
- **CSRF:** načíst `GET /api/v1/auth/csrf`, převzít `headerName` a `token` a připojit je jako HTTP header při přihlášení, odhlášení, aktualizaci profilu, založení a úpravě skupiny, přidání a odebrání člena, vytvoření sportovní akce, založení diskuzního vlákna, přidání komentáře a odpovědi na komentář. Registrace `POST /api/v1/users` je aktuálně z CSRF vyňata. Token se může změnit po přihlášení/odhlášení; pak ho znovu načíst.
- **Content-Type:** běžné JSON requesty `application/json`. **Přihlášení je výjimka**: `application/x-www-form-urlencoded`, parametry `login` a `password`.
- **Časy:** JSON datumy jsou serializované `OffsetDateTime`, tedy ISO-8601 s offsetem, např. `2026-11-23T19:30:00Z`. `updatedAt` může být `null`.
- **Chybové odpovědi:** validační/konfliktní chyby z `sportmeet-user` a validační, autorizační, „nenalezeno“ a konfliktní chyby z `sportmeet-group` mají formát Spring `ProblemDetail` (typicky `type`, `title`, `status`, `detail`, případně `instance`). Bezpečnostní `401/403` a neúspěšné přihlášení mohou mít **prázdné tělo**. FE nesmí automaticky předpokládat JSON u všech chyb.
- **Nedokumentované endpointy:** například ověření e-mailu a obecné `GET /api/v1/users/{id}` **nejsou implementované**. Stejně tak nejsou implementované výpis a zrušení skupiny, změna role ani zobrazení historie skupiny (`GET /api/v1/groups`, `DELETE /api/v1/groups/{id}` apod.). `Location` hlavička registrace sice na `/api/v1/users/{id}` odkazuje, ale neimplikuje existenci GET endpointu.
- **Chybové odpovědi:** validační/konfliktní chyby z `sportmeet-user` a validační, autorizační, „nenalezeno“ a konfliktní chyby z `sportmeet-group` a chyby operací s akcemi z `sportmeet-event` a chyby diskuzí z `sportmeet-discussion` mají formát Spring `ProblemDetail` (typicky `type`, `title`, `status`, `detail`, případně `instance`). Bezpečnostní `401/403` a neúspěšné přihlášení mohou mít **prázdné tělo**. FE nesmí automaticky předpokládat JSON u všech chyb.

## 1. Získání CSRF tokenu

**GET** `/api/v1/auth/csrf` · veřejný · bez request body.

**200 OK** (`Cache-Control: no-store`):

```json
{
  "headerName": "X-CSRF-TOKEN",
  "token": "example-token-value"
}
```

`headerName` je součást kontraktu; nepředpokládejte pevný název hlavičky v klientovi. Hodnota tokenu je proměnlivá. Běžný test: `GET` vrátí neprázdné obě položky; mutační volání bez hlavičky selže s `403`.

## Obnova zapomenutého hesla (US-03-06)

Obnova hesla **nevyžaduje přihlášení**, obě operace však vyžadují CSRF token z `GET /api/v1/auth/csrf`. Ověření oprávnění probíhá
pomocí jednorázového odkazu odeslaného na **aktuálně uloženou e-mailovou adresu uživatele**. Registrace bez ověření e-mailu zůstává
beze změny; riziko chybně zadané nebo cizí e-mailové adresy je nutné přijmout jako známé bezpečnostní omezení.

**POST `/api/v1/auth/password-reset-requests`** – zahájení

```json
{ "email": "runner@example.com" }
```

- **202 Accepted** pro existující, neexistující i nezpůsobilý účet; stejná prázdná odpověď také po dosažení limitu dané e-mailové
  adresy.
- **429 Too Many Requests** s `Retry-After` při překročení limitu IP adresy.
- **400 Bad Request** pro chybně strukturovaný nebo neplatný vstup; **403** bez platného CSRF.
- Pro `ACTIVE` účet se vydá 256bitový náhodný jednorázový token s konfigurovatelnou expirací, standardně 30 minut. Jeho hash se
  uloží do PostgreSQL a po commitu se asynchronně odešle e-mail. Nová žádost odvolá předchozí nepoužité tokeny daného účtu.
- Limity jedné instance aplikace: 10 žádostí/IP/hodina, 3 žádosti/normalizovaný e-mail/hodina. U více instancí je nutné zavést
  sdílený rate limiter.

**POST `/api/v1/auth/password-reset`** – dokončení

```json
{
  "token": "jednorazovy-token-z-emailu",
  "newPassword": "NewSafePassword-456!",
  "confirmation": "NewSafePassword-456!"
}
```

- **204 No Content** při úspěchu; uživatel není automaticky přihlášen.
- **400 Bad Request** při neplatném, použitém, expirovaném tokenu, neplatném hesle či rozdílném potvrzení. Chyba neobsahuje
  tajemství.
- **429 Too Many Requests** s `Retry-After` po překročení limitu 10 pokusů/IP/5 minut; **403** bez CSRF.
- Heslo používá stejná pravidla jako registrace (8 znaků až 72 UTF-8 bajtů), nesmí být shodné s původním.
- V jedné transakci se uloží nový BCrypt hash, spotřebují/odvolají tokeny a vznikne jeden záznam `PASSWORD_RESET` bez hesel nebo
  tokenů.
- Všechny staré sessions jsou zneplatněny pomocí serverově ověřované revize přihlašovacích údajů; Spring Session JDBC následně
  provede jejich fyzické odstranění, je-li dostupné.
- Reset je dostupný jen pro `ACTIVE` účet, jeho stav nikdy nemění.

**Bezpečnost resetovacího odkazu:** Frontend musí převzít token z URL a odstranit jej z adresního řádku (např.
`history.replaceState`) ještě před načítáním externích zdrojů. Stránka nesmí posílat token do analytiky, referreru ani logů, nesmí
jej ukládat do `localStorage` a má používat `Referrer-Policy: no-referrer` a `Cache-Control: no-store`. Produkční
`PASSWORD_RESET_URL` musí být HTTPS a nesmí být odvozena z HTTP hlaviček.

**Provozní omezení:** SMTP doručování je nyní best-effort asynchronní po commitu, nikoli garantované; při výpadku infrastruktury
může být token vydán, ale e-mail nedoručen. Garantované opakování by vyžadovalo outbox.

## 2. Přihlášení

**POST** `/api/v1/auth/login` · veřejný · `application/x-www-form-urlencoded` · vyžaduje CSRF.

| Form parametr | Typ | Povinný | Popis |
|---|---|---|---|
| `login` | string | ano | Uživatelské přihlašovací jméno (ne e-mail, pokud se liší). Na backendu se normalizuje. |
| `password` | string | ano | Heslo uživatele. |

```http
POST /api/v1/auth/login HTTP/1.1
Content-Type: application/x-www-form-urlencoded
X-CSRF-TOKEN: <získaný-token>

login=runner&password=ExamplePassword123
```

**204 No Content:** žádné JSON tělo; autentizace je držena serverovou session/cookie.
**401 Unauthorized:** nesprávné údaje / účet nepovolený pro přihlášení (bez těla).
**403 Forbidden:** chybějící či neplatný CSRF token.

Testy: přihlášení správnými údaji, nesprávné heslo, nepřihlášená session před loginem, změna session, přístup k chráněným endpointům po loginu.

## 3. Aktuální session

**GET** `/api/v1/auth/session` · vyžaduje přihlášení · bez request body.

**200 OK:**

```json
{ "login": "runner" }
```

**401 Unauthorized:** není platná autentizovaná session. Pro FE použitelné jako kontrola přihlášení po načtení stránky.

## 4. Odhlášení

**POST** `/api/v1/auth/logout` · vyžaduje CSRF · bez request body.

**204 No Content:** Spring Security zneplatní HTTP session, vyčistí autentizaci a smaže cookie `SESSION`. **403** při chybějícím CSRF. Následující `GET /api/v1/auth/session` má vrátit **401**.

## 5. Registrace uživatele

**POST** `/api/v1/users` · veřejný · JSON · bez CSRF (současná výjimka).

| Pole | Typ | Povinné | API validace / aplikační pravidlo |
|---|---|---|---|
| `login` | string | ano | neprázdné; po `strip()` a převodu na malá písmena délka **2–80**, unikátní |
| `displayName` | string | ano | neprázdné; po `strip()` délka **1–255** |
| `email` | string | ano | neprázdné, po normalizaci max **254**, kontrola e-mailového vzoru, unikátní |
| `password` | string | ano | minimálně **8 znaků**, maximálně **72 UTF-8 bajtů** (BCrypt omezení) |

```json
{
  "login": "Runner",
  "displayName": "Sportovec",
  "email": "Runner@example.com",
  "password": "ExamplePassword123"
}
```

**201 Created**, `Location: /api/v1/users/42`:

```json
{
  "id": 42,
  "login": "runner",
  "displayName": "Sportovec",
  "email": "runner@example.com",
  "state": "ACTIVE"
}
```

`state` je aktuálně přímo `ACTIVE` (žádné potvrzení e-mailu po registraci). `password` ani `passwordHash` se nikdy nevrací. **400 Bad Request** pro neplatný JSON / pole / doménovou validaci; **409 Conflict** pro duplicitní login nebo e-mail. Tyto chyby používají `ProblemDetail`.

## 6. Vlastní profil

**GET** `/api/v1/users/me` · vyžaduje přihlášení · bez request body.

**200 OK:**

```json
{
  "id": 42,
  "login": "runner",
  "displayName": "Sportovec",
  "email": "runner@example.com",
  "state": "ACTIVE",
  "createdAt": "2026-11-23T19:30:00Z",
  "updatedAt": null
}
```

Možné `state`: `ACTIVE`, `DISABLED`, `BLOCKED`; běžné zobrazení přes fasádu vyžaduje aktivní platný účet. **401 Unauthorized** bez přihlášení; **404 Not Found** pokud aktuální platný/aktivní uživatel není nalezen. ID uživatele se neposílá v URL ani requestu: získá se z autentizovaného principala.

## 7. Úprava vlastního profilu

**PATCH** `/api/v1/users/me` · vyžaduje přihlášení a CSRF · JSON.

| Pole | Typ | Povinné | Pravidla |
|---|---|---|---|
| `displayName` | string | ne | je-li uvedeno nenulové, po `strip()` 1–255 znaků |
| `email` | string | ne | je-li uveden nenulový, validní e-mail max 254 znaků, unikátní; normalizace na malá písmena |

```json
{ "displayName": "Nové jméno" }
```

Lze poslat i obě pole zároveň. Vynechaná pole zůstávají beze změny. Tělo s oběma poli chybějícími nebo `null` skončí chybou `400`. Neznámá pole (např. `state`, `login`) jsou explicitně odmítána `400`.

**200 OK:** stejné atributy jako `GET /api/v1/users/me`, již s novými hodnotami a zpravidla novým `updatedAt`.

**400** neplatné údaje / neznámé pole; **401** nepřihlášený; **403** bez CSRF; **404** chybějící či neaktivní účet; **409** duplicitní e-mail nebo souběžná modifikace (`@Version`). Změna stejnou hodnotou je no-op bez dalšího záznamu historie.

**Pozor:** aktuální implementace změnu e-mailu provádí okamžitě **bez ověření nové adresy**. Je to popis současného stavu, nikoli bezpečnostní doporučení.

## 8. Historie změn vlastního účtu

**GET** `/api/v1/users/me/history?page=0&size=20` · vyžaduje přihlášení.

| Query parametr | Typ | Výchozí | Omezení |
|---|---|---|---|
| `page` | integer | `0` | ≥ 0; stránkování od nuly |
| `size` | integer | `20` | 1–100 |

**200 OK:**

```json
{
  "content": [
    {
      "id": 88,
      "attributeName": "DISPLAY_NAME",
      "oldValue": "Sportovec",
      "newValue": "Nové jméno",
      "changedBy": 42,
      "changedByType": "USER",
      "changedAt": "2026-11-23T19:40:00Z"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

`attributeName`: `DISPLAY_NAME`, `EMAIL`, `PASSWORD`, `STATE`. `changedByType` je enum technického auditního aktéra (např. `USER`); `changedBy` může být `null` pro systémovou změnu. `oldValue` a `newValue` mohou být `null`, u citlivých hodnot se nezaznamenávají. Historie je řazená sestupně podle `changedAt` a `id`. **400** pro neplatné stránkování; **401** bez session; **404** chybějící/neaktivní účet. Prázdná historie vrací `content: []`.

## 9. Založení sportovní skupiny

**POST** `/api/v1/groups` · vyžaduje přihlášení a CSRF · JSON.

Přihlášený uživatel se stává jediným aktivním vlastníkem (`OWNER`) nové skupiny. Skupina, členství vlastníka i jeho záznam v historii skupiny se ukládají v jedné transakci. Vzniká v ní i prázdná diskuze skupiny (viz sekce 17); když se ji nepodaří uložit, nevznikne ani skupina. Vlastník se nikdy neposílá v těle: získá se z autentizovaného principala.

| Pole | Typ | Povinné | API validace / aplikační pravidlo |
|---|---|---|---|
| `name` | string | ano | neprázdné; po `strip()` bez řídicích znaků, aspoň jeden viditelný znak, max **100** znaků |
| `description` | string | ne | po `strip()` max **2000** znaků; řídicí znaky kromě konců řádků a tabulátorů se odmítají; `null` nebo text bez viditelného znaku se uloží jako `null` |
| `visibility` | string | ne | `PUBLIC` nebo `PRIVATE`; při vynechání nebo `null` se použije `PRIVATE` |

```json
{
  "name": "  Florbal Ostrava – Poruba ",
  "description": "Pravidelné tréninky každé úterý",
  "visibility": "PUBLIC"
}
```

**201 Created**, `Location: /api/v1/groups/1`:

```json
{
  "id": 1,
  "name": "Florbal Ostrava – Poruba",
  "description": "Pravidelné tréninky každé úterý",
  "visibility": "PUBLIC"
}
```

`name` a `description` se vrací normalizované (ořezané). Odpověď neobsahuje interní příznak platnosti, auditní údaje ani členy skupiny. Názvy skupin nejsou unikátní. Neznámá pole v těle (např. `ownerId` nebo překlep `visiblity`) se odmítají `400`, aby klient nepředpokládal, že se použila. `Location` odkazuje na detail skupiny `GET /api/v1/groups/{id}` (sekce 10).

Význam `visibility`: `PUBLIC` – skupinu lze najít a kdokoli o členství může požádat; `PRIVATE` – skupina je viditelná jen členům, do skupiny se vstupuje pozváním.

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | chybějící/prázdný `name`, neplatný JSON, neznámé pole, neznámá hodnota `visibility` | `ProblemDetail`, `title` = `Invalid group data`, `detail` = `Group data failed validation.` |
| **400** | řídicí znaky, název bez viditelného znaku, název delší než 100 znaků nebo popis delší než 2000 znaků | `ProblemDetail`, `title` = `Invalid group data`, `detail` s porušeným pravidlem |
| **401** | uživatel není přihlášen | bez těla |
| **403** | chybějící nebo neplatný CSRF token | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | uživatel je přihlášen, ale jeho účet už není `ACTIVE` (např. byl zablokován po přihlášení) | `ProblemDetail`, `title` = `User account not active` |

```json
{
  "type": "about:blank",
  "title": "Invalid group data",
  "status": 400,
  "detail": "Group name must have at most 100 characters.",
  "instance": "/api/v1/groups"
}
```

Chybové odpovědi nikdy nevracejí vložené hodnoty ani stack trace. Pořadí kontrol: nejdříve se ověří přihlášení a CSRF, poté Bean Validation (`name`), potom aktivní stav účtu a nakonec obchodní validace délek; uživatel s neaktivním účtem tedy dostane `403`, aniž by se dozvěděl cokoli o platnosti zbylých údajů.

Role členů (`OWNER`, `SECONDARY_OWNER`, `MEMBER`) vrací detail skupiny (sekce 10). Stavy členství (`ACTIVE`, `ENDED`) se přes REST API nevystavují; detail obsahuje jen aktuální členy.

## 10. Detail sportovní skupiny

**GET** `/api/v1/groups/{id}` · vyžaduje přihlášení · bez request body.

| Path parametr | Typ | Popis |
|---|---|---|
| `id` | integer (int64) | ID skupiny; nečíselná hodnota vrací `400` |

Rozsah odpovědi závisí na členství přihlášeného uživatele, ne na viditelnosti skupiny:

| Kdo se ptá | Odpověď |
|---|---|
| aktuální člen (jakákoli role, veřejná i soukromá skupina) | `200`, celý detail včetně `myRole` a `members` |
| nečlen veřejné skupiny | `200`, jen základní údaje; `myRole` a `members` jsou `null` |
| nečlen soukromé skupiny, bývalý člen soukromé skupiny | `404` |
| kdokoli u zneplatněné nebo neexistující skupiny | `404` |

**200 OK** (aktuální člen):

```json
{
  "id": 1,
  "name": "Florbal Ostrava – Poruba",
  "description": "Pravidelné tréninky každé úterý",
  "visibility": "PRIVATE",
  "version": 0,
  "myRole": "OWNER",
  "members": [
    { "userId": 42, "displayName": "Sportovec", "role": "OWNER" },
    { "userId": 57, "displayName": "Jana", "role": "SECONDARY_OWNER" },
    { "userId": 63, "displayName": "Petr", "role": "MEMBER" }
  ]
}
```

**200 OK** (nečlen veřejné skupiny):

```json
{
  "id": 2,
  "name": "Běh Ostrava",
  "description": null,
  "visibility": "PUBLIC",
  "version": 3,
  "myRole": null,
  "members": null
}
```

`version` je aktuální verze skupiny. Klient ji posílá zpět při úpravě (sekce 11), aby nepřepsal změnu, kterou mezitím uložil někdo jiný. `members` obsahuje jen aktuální členy (stav `ACTIVE`, technicky platné členství), seřazené podle role (`OWNER`, `SECONDARY_OWNER`, `MEMBER`), pak podle `displayName` (česká abeceda) a nakonec podle `userId`. Členové se neidentifikují loginem ani e-mailem. `myRole` slouží jen pro UI (např. zobrazení tlačítek); každou operaci server znovu autorizuje.

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | `id` není číslo | `ProblemDetail`, `title` = `Invalid group request`, `detail` = `Group identifier must be a number.` |
| **401** | uživatel není přihlášen | bez těla |
| **403** | účet přihlášeného uživatele už není `ACTIVE` | `ProblemDetail`, `title` = `User account not active` |
| **404** | skupina neexistuje, je zneplatněná, nebo je soukromá a uživatel není jejím aktuálním členem | `ProblemDetail`, `title` = `Group not found`, `detail` = `Group not found.` |

Všechny důvody `404` mají záměrně stejnou odpověď, aby nečlen nezjistil, že soukromá skupina existuje.

## 11. Úprava sportovní skupiny

**PATCH** `/api/v1/groups/{id}` · vyžaduje přihlášení a CSRF · JSON.

Mění název, popis a viditelnost skupiny. Smí jen aktuální vlastník (`OWNER`). Každá skutečně změněná vlastnost se zapíše do historie skupiny (`T_GROUP_HISTORY`) ve stejné transakci jako změna. Historie se zatím přes REST API nevystavuje.

| Path parametr | Typ | Popis |
|---|---|---|
| `id` | integer (int64) | ID skupiny; nečíselná hodnota vrací `400` |

| Pole | Typ | Povinné | Pravidla |
|---|---|---|---|
| `name` | string | ne | je-li uvedeno nenulové, platí stejná pravidla jako při založení: po `strip()` bez řídicích znaků, aspoň jeden viditelný znak, max **100** znaků |
| `description` | string | ne | je-li uveden nenulový, nahradí současný popis; pravidla jako při založení; `""` nebo text bez viditelného znaku popis odstraní (uloží se `null`) |
| `visibility` | string | ne | `PUBLIC` nebo `PRIVATE` |
| `version` | integer (int64) | **ano** | `version` z detailu skupiny (sekce 10), ze kterého klient vychází |

```json
{
  "name": "Florbal Ostrava",
  "description": "",
  "visibility": "PUBLIC",
  "version": 0
}
```

Vynechané pole nebo `null` znamená „beze změny“. Aspoň jedno z polí `name`, `description` a `visibility` musí být uvedené, jinak `400`. Neznámá pole (např. `valid` nebo `ownerId`) se odmítají `400`. Pokud klient pošle stejné hodnoty, jaké už jsou uložené, nic se neuloží, `version` se nezmění a nevznikne záznam historie.

**200 OK:** stejné atributy jako detail skupiny pro člena (sekce 10), už s novými hodnotami a novou `version`:

```json
{
  "id": 1,
  "name": "Florbal Ostrava",
  "description": null,
  "visibility": "PUBLIC",
  "version": 1,
  "myRole": "OWNER",
  "members": [
    { "userId": 42, "displayName": "Sportovec", "role": "OWNER" }
  ]
}
```

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | chybějící `version`, neplatný JSON, neznámé pole, neznámá hodnota `visibility` | `ProblemDetail`, `title` = `Invalid group data`, `detail` = `Group data failed validation.` |
| **400** | žádná vlastnost ke změně, řídicí znaky, název bez viditelného znaku, název delší než 100 znaků nebo popis delší než 2000 znaků | `ProblemDetail`, `title` = `Invalid group data`, `detail` s porušeným pravidlem (např. `At least one group attribute must be provided.`) |
| **400** | `id` není číslo | `ProblemDetail`, `title` = `Invalid group request`, `detail` = `Group identifier must be a number.` |
| **401** | uživatel není přihlášen | bez těla |
| **403** | chybějící nebo neplatný CSRF token | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | účet přihlášeného uživatele už není `ACTIVE` | `ProblemDetail`, `title` = `User account not active` |
| **403** | uživatel skupinu vidí, ale není `OWNER` (zástupce vlastníka, člen, nečlen veřejné skupiny) | `ProblemDetail`, `title` = `Operation not allowed`, `detail` = `You are not allowed to perform this operation on the group.` |
| **404** | skupina neexistuje, je zneplatněná, nebo je soukromá a uživatel není jejím aktuálním členem | `ProblemDetail`, `title` = `Group not found`, `detail` = `Group not found.` |
| **409** | `version` neodpovídá aktuální verzi skupiny (skupinu mezitím změnil někdo jiný), nebo souběžná úprava | `ProblemDetail`, `title` = `Group modified concurrently`, `detail` = `The group was changed in the meantime. Reload it and try again.` |

Při `409` má klient znovu načíst detail, ukázat uživateli aktuální hodnoty a změnu zopakovat s novou `version`. Pořadí kontrol: přihlášení a CSRF, Bean Validation (`version`, formát JSON), aktivní účet, existence a viditelnost skupiny, role `OWNER`, obchodní validace údajů a nakonec `version`. Nečlen soukromé skupiny tak dostane `404` dřív, než se dozví cokoli dalšího, a uživatel bez oprávnění dostane `403` bez ohledu na platnost údajů.

## 12. Přidání člena do skupiny

**POST** `/api/v1/groups/{id}/members` · vyžaduje přihlášení a CSRF · JSON.

Přímo přidá registrovaného aktivního uživatele do skupiny s rolí `MEMBER`. Smí `OWNER` a `SECONDARY_OWNER`. Vznik členství se zapíše do historie skupiny ve stejné transakci.

| Path parametr | Typ | Popis |
|---|---|---|
| `id` | integer (int64) | ID skupiny; nečíselná hodnota vrací `400` |

| Pole | Typ | Povinné | Pravidla |
|---|---|---|---|
| `login` | string | ano | neprázdný login přidávaného uživatele; mezery okolo a velikost písmen nevadí (normalizuje se stejně jako při registraci) |

```json
{ "login": "jana" }
```

Roli ani nic jiného poslat nelze: neznámá pole (např. `role`) se odmítají `400`.

**201 Created** (bez hlavičky `Location`): stejné atributy jako detail skupiny pro člena (sekce 10), už s novým členem a s `version` zvýšenou o jedna. Tuto `version` lze rovnou použít pro úpravu skupiny (sekce 11).

```json
{
  "id": 1,
  "name": "Florbal Ostrava",
  "description": null,
  "visibility": "PRIVATE",
  "version": 2,
  "myRole": "OWNER",
  "members": [
    { "userId": 42, "displayName": "Sportovec", "role": "OWNER" },
    { "userId": 57, "displayName": "Jana", "role": "MEMBER" }
  ]
}
```

Bývalého člena (členství `ENDED`) lze přidat znovu: vznikne nové členství a staré zůstane jako historie. Přidání nevyžaduje `version` od klienta. Souběžné změny skupiny nebo jejích členů ale server pozná a druhý požadavek odmítne `409`.

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | chybějící nebo prázdný `login`, neplatný JSON, neznámé pole | `ProblemDetail`, `title` = `Invalid group data`, `detail` = `Group data failed validation.` |
| **400** | `id` není číslo | `ProblemDetail`, `title` = `Invalid group request`, `detail` = `Group identifier must be a number.` |
| **401** | uživatel není přihlášen | bez těla |
| **403** | chybějící nebo neplatný CSRF token | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | účet přihlášeného uživatele už není `ACTIVE` | `ProblemDetail`, `title` = `User account not active` |
| **403** | uživatel skupinu vidí, ale není `OWNER` ani `SECONDARY_OWNER` (člen, nečlen veřejné skupiny) | `ProblemDetail`, `title` = `Operation not allowed`, `detail` = `You are not allowed to perform this operation on the group.` |
| **404** | skupina neexistuje, je zneplatněná, nebo je soukromá a uživatel není jejím aktuálním členem | `ProblemDetail`, `title` = `Group not found`, `detail` = `Group not found.` |
| **404** | uživatel s tímto loginem neexistuje nebo není aktivní | `ProblemDetail`, `title` = `User not found`, `detail` = `No active user with this login exists.` |
| **409** | uživatel už je aktuálním členem skupiny (i vlastník, který přidává sám sebe) | `ProblemDetail`, `title` = `Already a member`, `detail` = `The user is already an active member of the group.` |
| **409** | souběžná změna skupiny nebo jejích členů (např. dva současné pokusy přidat stejného uživatele) | `ProblemDetail`, `title` = `Group modified concurrently`, `detail` = `The group was changed in the meantime. Reload it and try again.` |

Pořadí kontrol: přihlášení a CSRF, Bean Validation (`login`, formát JSON), aktivní účet, existence a viditelnost skupiny, role a teprve potom přidávaný login. Uživatel bez oprávnění proto dostane `403` (nebo `404` u soukromé skupiny) i pro neexistující login a nezjistí, které loginy existují. Odpověď nikdy neobsahuje zaslaný login.

## 13. Moje skupiny

**GET** `/api/v1/users/me/groups?page=0&size=20` · vyžaduje přihlášení · bez request body.

Vrací platné skupiny, ve kterých má přihlášený uživatel aktuální členství (stav `ACTIVE`, technicky platné), a jeho roli v každé z nich. Ukončená členství a zneplatněné skupiny se nevracejí. Endpoint leží pod `/api/v1/users/me`, ale poskytuje ho modul `sportmeet-group`.

| Query parametr | Typ | Výchozí | Omezení |
|---|---|---|---|
| `page` | integer | `0` | ≥ 0; stránkování od nuly |
| `size` | integer | `20` | 1–100 |

**200 OK:**

```json
{
  "content": [
    { "id": 3, "name": "Atletika", "visibility": "PUBLIC", "myRole": "OWNER" },
    { "id": 1, "name": "Florbal Ostrava", "visibility": "PRIVATE", "myRole": "MEMBER" }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 2,
  "totalPages": 1
}
```

Položky jsou seřazené podle `name`, při shodě podle `id`, takže stránky jsou stabilní. Řazení provádí databáze podle své collation a nemusí přesně odpovídat české abecedě (např. „Ch“). Podrobnosti o skupině vrací detail (sekce 10). Uživatel bez skupin a stránka za koncem vracejí `content: []` se správným `totalElements`.

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | `page` záporné, `size` mimo 1–100, nebo příliš velké `page` (offset `page * size` přesahuje rozsah int) | `ProblemDetail`, `title` = `Invalid group data`, `detail` s porušeným pravidlem (např. `Page size must be between 1 and 100.`) |
| **400** | `page` nebo `size` není číslo | `ProblemDetail`, `title` = `Invalid group request`, `detail` = `Paging parameters must be numbers.` |
| **401** | uživatel není přihlášen | bez těla |
| **403** | účet přihlášeného uživatele už není `ACTIVE` | `ProblemDetail`, `title` = `User account not active` |

Stránkování se kontroluje před stavem účtu, stejně jako u historie účtu (sekce 8).

## 14. Vytvoření jednorázové sportovní akce (US-05-01)

**POST** `/api/v1/groups/{groupId}/events` · vyžaduje přihlášení a CSRF · JSON.

Akci může vytvořit pouze aktivní člen platné skupiny s rolí `OWNER` nebo `SECONDARY_OWNER`.
Autor se určuje podle přihlášené session, neposílá se v requestu. Organizátor není
při vytvoření automaticky přihlášen na akci a nevzniká záznam účasti.

| Pole | Typ | Povinné | API validace / aplikační pravidlo |
|---|---|---|---|
| `title` | string | ano | po `strip()` neprázdný text s viditelným znakem, max **150**, bez řídicích znaků |
| `description` | string/null | ne | po `strip()` max **2000**; bez nepovolených řídicích znaků; prázdný text se ukládá jako `null` |
| `place` | string | ano | po `strip()` neprázdný text s viditelným znakem, max **255**, bez řídicích znaků |
| `startsAt` | ISO-8601 datetime s offsetem | ano | musí ležet striktně v budoucnosti |
| `endsAt` | ISO-8601 datetime s offsetem | ano | musí být po `startsAt` |
| `registrationDeadline` | ISO-8601 datetime s offsetem | ano | musí ležet striktně v budoucnosti a před `startsAt` |
| `capacityLimit` | integer/null | ne | kladné číslo; `null` znamená neomezenou kapacitu |

Příklad:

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

**201 Created**, `Location: /api/v1/groups/42/events/105`:

```json
{
  "id": 105,
  "groupId": 42,
  "authorId": 17,
  "title": "Florbalový trénink",
  "description": "Večerní trénink",
  "place": "Sportovní hala",
  "startsAt": "2027-01-15T18:00:00+01:00",
  "endsAt": "2027-01-15T19:30:00+01:00",
  "registrationDeadline": "2027-01-14T18:00:00+01:00",
  "capacityLimit": 20,
  "status": "PLANNED"
}
```

Datumy se zpracovávají jako `OffsetDateTime`; validace porovnává časové okamžiky vůči
`OffsetDateTime.now(ZoneOffset.UTC)`. Nová akce má stav `PLANNED` a je platná.
Request neobsahuje `groupId`, `authorId`, `status`, auditní údaje ani `version`.
S akcí vzniká ve stejné transakci její prázdná diskuze (bez vláken, viz sekce 16); když se ji nepodaří
uložit, nevznikne ani akce.

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | neplatný JSON, chybný formát datumů, chybějící údaje, neplatné délky, časové podmínky nebo kapacita | `ProblemDetail`, titulek `Invalid event request` nebo `Invalid event data` |
| **401** | chybějící session | bez zaručeného JSON těla |
| **403** | chybějící CSRF, neaktivní účet nebo nedostatečná role/členství | chyby autorizace mohou mít `ProblemDetail`; CSRF obvykle bez něj |
| **404** | cílová skupina neexistuje, je neplatná nebo není přístupná | `ProblemDetail`, `Group not found` |
| **409** | konflikt při souběžné změně skupiny nebo členství | `ProblemDetail`, `Group modified concurrently` |

Ukládání probíhá transakčně. Oprávnění se ověřuje přes veřejný kontrakt modulu
`group`; změna skupiny nebo členství během vytváření může vyvolat konflikt.
`Location` označuje vytvořený resource a je dostupný přes GET detailu akce. Opakování akcí, seskupování a potvrzování účasti budou
přidány samostatně.

## 14. Odebrání člena ze skupiny

**DELETE** `/api/v1/groups/{id}/members/{userId}` · vyžaduje přihlášení a CSRF · bez request body.

Ukončí aktuální členství vybraného uživatele ve skupině. Smí `OWNER`, a to jen u člena s rolí `MEMBER`. Členství se nemaže: přejde do stavu `ENDED`, dostane čas ukončení (`ENDED_AT`) a zůstane jako historie. Ukončení se zapíše do historie skupiny (`T_GROUP_HISTORY`, změna `MEMBERSHIP_STATUS` z `ACTIVE` na `ENDED` s ID ukončeného členství) ve stejné transakci. Historie se zatím přes REST API nevystavuje.

| Path parametr | Typ | Popis |
|---|---|---|
| `id` | integer (int64) | ID skupiny; nečíselná hodnota vrací `400` |
| `userId` | integer (int64) | ID uživatele, jehož členství se ukončuje, tak jak ho vrací `members[].userId` v detailu skupiny (sekce 10); nečíselná hodnota vrací `400` |

**Kdo smí odebrat koho.** Zatím platí jen schválené minimum:

| Odebírá \ Odebíraný | `OWNER` | `SECONDARY_OWNER` | `MEMBER` |
|---|---|---|---|
| `OWNER` | ne (`409`) | ne (`409`) | **ano** |
| `SECONDARY_OWNER` | ne (`403`) | ne (`403`) | ne (`403`) |
| `MEMBER`, nečlen veřejné skupiny | ne (`403`) | ne (`403`) | ne (`403`) |

Povoleno je tedy pouze `OWNER` → `MEMBER`. Ostatní kombinace (odebrání `SECONDARY_OWNER` vlastníkem a jakékoli odebírání zástupcem vlastníka) čekají na rozhodnutí týmu a do té doby jsou zakázané. Odebrání vlastníka je zakázané vždy, nezávisle na této tabulce, včetně vlastníka, který odebírá sám sebe.

**200 OK:** stejné atributy jako detail skupiny pro člena (sekce 10): odebraný člen už v `members` není, `version` je o jedna vyšší a `myRole` je role toho, kdo odebíral. Tuto `version` lze rovnou použít pro úpravu skupiny (sekce 11).

```json
{
  "id": 1,
  "name": "Florbal Ostrava",
  "description": null,
  "visibility": "PRIVATE",
  "version": 3,
  "myRole": "OWNER",
  "members": [
    { "userId": 42, "displayName": "Sportovec", "role": "OWNER" }
  ]
}
```

| Stav | Příčina | Tělo |
|---|---|---|
| **400** | `id` není číslo | `ProblemDetail`, `title` = `Invalid group request`, `detail` = `Group identifier must be a number.` |
| **400** | `userId` není číslo | `ProblemDetail`, `title` = `Invalid group request`, `detail` = `User identifier must be a number.` |
| **401** | uživatel není přihlášen | bez těla |
| **403** | chybějící nebo neplatný CSRF token | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | účet přihlášeného uživatele už není `ACTIVE` | `ProblemDetail`, `title` = `User account not active` |
| **403** | uživatel skupinu vidí, ale jeho role nesmí odebírat nikoho (`SECONDARY_OWNER`, `MEMBER`, nečlen veřejné skupiny) | `ProblemDetail`, `title` = `Operation not allowed`, `detail` = `You are not allowed to perform this operation on the group.` |
| **404** | skupina neexistuje, je zneplatněná, nebo je soukromá a uživatel není jejím aktuálním členem | `ProblemDetail`, `title` = `Group not found`, `detail` = `Group not found.` |
| **404** | uživatel ve skupině žádné platné členství nemá (nikdy nebyl členem, neexistuje, nebo je členem jiné skupiny) | `ProblemDetail`, `title` = `Member not found`, `detail` = `The user is not a member of the group.` |
| **409** | uživatel nemá aktuální členství, ale má už ukončené (opakované odebrání) | `ProblemDetail`, `title` = `Membership already ended`, `detail` = `The membership has already ended.` |
| **409** | odebíraný je `OWNER`, včetně vlastníka, který odebírá sám sebe | `ProblemDetail`, `title` = `Member cannot be removed`, `detail` = `The group owner cannot be removed.` |
| **409** | role odebíraného není v tabulce výše povolená pro roli odebírajícího (zatím `SECONDARY_OWNER`) | `ProblemDetail`, `title` = `Member cannot be removed`, `detail` = `Members with this role cannot be removed.` |
| **409** | souběžná změna skupiny nebo jejích členů (např. dva současné pokusy odebrat stejného člena) | `ProblemDetail`, `title` = `Group modified concurrently`, `detail` = `The group was changed in the meantime. Reload it and try again.` |

Pořadí kontrol (záměrně, aby se neoprávněný nic nedozvěděl): přihlášení a CSRF, typ `id` a `userId`, aktivní účet, existence a platnost skupiny, viditelnost skupiny (nečlen soukromé skupiny dostane `404`), oprávnění role odebírajícího (`403`), cílové členství (aktuální, jen ukončené `409`, žádné `404`), cíl je `OWNER` (`409`), role cíle v tabulce (`409`) a nakonec ukončení. Uživatel bez oprávnění proto dostane `403` (nebo `404` u soukromé skupiny) pro jakékoli `userId` a nezjistí, kdo je členem; `Member not found` a `Membership already ended` vidí jen `OWNER`, který seznam členů zná. `userId` člena z jiné skupiny vrací `404 Member not found`, takže podvržením ID v URL nelze odebrat člena cizí skupiny.

**Co se stane s daty.** Řádek členství se fyzicky nemaže: stav `ACTIVE` se změní na `ENDED`, vyplní se `ENDED_AT` a členství zůstane technicky platné; role, skupina, uživatel a čas vzniku se nemění. Vznikne právě jeden záznam historie. Účet odebraného uživatele ani jeho členství v jiných skupinách se nemění. Dva souběžné pokusy odebrat téhož člena nikdy neuspějí oba: druhý skončí `409` (`Group modified concurrently`, nebo `Membership already ended`, přijde-li až po dokončení prvního). Odebraného uživatele lze později přidat znovu (sekce 12): vznikne nové členství a staré zůstane jako historie.

**Dopad na přístup odebraného.** Oprávnění se vyhodnocuje z aktuálního členství při každém požadavku, takže odebraný uživatel ztrácí oprávnění plynoucí z členství okamžitě, i když zůstává přihlášený. Soukromá skupina mu vrací `404`, u veřejné skupiny vidí jen základní údaje (`myRole` a `members` jsou `null`) a skupina zmizí z přehledu „moje skupiny“ (sekce 13). Jeho session, účet i ostatní skupiny dál fungují. Ztrácí i možnost číst diskuze u akcí skupiny a psát do nich (sekce 16). Dopady na akce, diskuzní příspěvky a notifikace zatím nejsou implementované.

## 15. Detail sportovní akce

**GET** `/api/v1/groups/{groupId}/events/{eventId}` · vyžaduje přihlášení · bez CSRF a request body.

Aktivní OWNER, SECONDARY_OWNER nebo MEMBER platné skupiny získá jedinou platnou akci.
Autorizace probíhá při každém požadavku, i pro PUBLIC skupinu. Odpověď má `Cache-Control: no-store`.

**200 OK**:

```json
{
  "id": 105,
  "groupId": 42,
  "author": {"userId": 17, "displayName": "Pavel"},
  "title": "Florbalový trénink",
  "description": null,
  "place": "Sportovní hala",
  "startsAt": "2027-01-15T17:00:00Z",
  "endsAt": "2027-01-15T18:30:00Z",
  "registrationDeadline": "2027-01-14T17:00:00Z",
  "capacityLimit": null,
  "status": "PLANNED",
  "cancelledAt": null,
  "completedAt": null,
  "version": 0
}
```

Časy jsou ISO-8601 v UTC. Stav je uložený, nikoli odvozený z termínu či uzávěrky.
`capacityLimit: null` znamená neomezenou kapacitu. Autor je původní autor, nikoli aktuální vlastník.
`version` je aktuální uložená verze. Účast, opakování, kolekce a diskuze nejsou součástí kontraktu.

| Stav | Příčina |
|---|---|
| 400 | nečíselné ID |
| 401 | nepřihlášený uživatel |
| 403 | neaktivní účet nebo nečlen PUBLIC skupiny |
| 404 | skupina neexistuje, je neplatná či skrytá; akce neexistuje, je neplatná nebo patří jinam |
| 500 | neočekávaná technická chyba |

Chyby používají existující konvence `ProblemDetail`; bezpečnostní a technické chyby nemusí mít JSON tělo.
GET nemění stav, verzi ani auditní údaje doménových entit.

## 16. Diskuze u sportovní akce (US-07-01 až US-07-05)

Organizační domluva k jednomu termínu: diskuze akce obsahuje vlákna, vlákno komentáře a komentář odpovědi. Přes API jde diskuzi akce číst, zakládat v ní vlákna, přidávat do nich komentáře, odpovídat na ně a dostávat nové komentáře v reálném čase. Úpravy a mazání zatím neexistují. Samotná diskuze se zvlášť nezakládá, vzniká spolu s akcí.

Některá pravidla jsou **předběžná**, dokud je tým nepotvrdí v KAN-481: přístup jen pro aktivní členy, čtení i psaní u zrušených a dokončených akcí, skrývání neplatných komentářů, neomezená hloubka odpovědí, vznik diskuze spolu s akcí a pravidla názvu vlákna a textu komentáře (viz [README modulu diskuzí](../sportmeet-discussion/README.md)). Přístup přes účast na akci (`GOING`) zatím neexistuje, doplní se s UC-06.

Endpointy `GET` vyžadují přihlášení, CSRF token nepotřebují a nic nezapisují. Číst, zakládat vlákna, přidávat komentáře i odpovídat smí jen **aktuální člen skupiny**, všechny role stejně; viditelnost `PUBLIC` přístup nedává. Oprávnění se ověřuje znovu při každém požadavku, takže ztráta členství se projeví hned, i uprostřed stránkování. Na stavu akce nezáleží: u zrušené a dokončené akce lze číst i psát, u neplatné ne.

### Diskuze a seznam vláken

**GET** `/api/v1/groups/{groupId}/events/{eventId}/discussion?page=0&size=20` · vyžaduje přihlášení · bez request body.

| Parametr | Kde | Typ | Výchozí | Popis |
|---|---|---|---|---|
| `groupId` | path | integer (int64) | – | ID skupiny |
| `eventId` | path | integer (int64) | – | ID akce této skupiny |
| `page` | query | integer | `0` | ≥ 0; stránkování vláken od nuly |
| `size` | query | integer | `20` | 1–100 |

**200 OK:**

```json
{
  "eventId": 12,
  "eventTitle": "Úterní trénink",
  "discussionId": 5,
  "threads": {
    "content": [
      { "id": 7, "title": "Doprava", "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-20T17:05:00Z" }
    ],
    "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
  }
}
```

Vlákna jsou od nejnovějších podle času vzniku, při shodě podle ID. `eventTitle` říká, ke které akci diskuze patří. Autor obsahuje jen `id` a `displayName`, nikdy login ani e-mail. Časy jsou v UTC (ISO-8601).

**Akce bez diskuze × prázdná diskuze.** V obou případech je odpověď `200` a `threads.content` je prázdné pole; liší se jen `discussionId`:

| Situace | `discussionId` | `threads.content` |
|---|---|---|
| Akce nemá platnou diskuzi (vznikla dřív, než se diskuze začala zakládat spolu s akcí) | `null` | `[]` |
| Diskuze existuje, ale nemá žádné vlákno | číslo | `[]` |

Nová akce má diskuzi hned, takže vrací číselné `discussionId`. Čtením se diskuze nezakládá a starším akcím se ani dodatečně nedoplní.

### Založení vlákna

**POST** `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads` · vyžaduje přihlášení a CSRF · JSON.

```json
{ "title": "Doprava" }
```

Tělo je JSON objekt s jediným polem `title`. Autora, čas vzniku, diskuzi i platnost určuje server; neznámá pole (např. `authorId`, `createdAt`, `discussionId`) se odmítají `400`.

Pravidla názvu:

- Server ořízne bílé znaky na začátku a na konci a takto upravený název uloží.
- Po oříznutí musí mít 1–150 znaků a aspoň jeden viditelný znak (název složený jen z mezer nebo neviditelných znaků neprojde).
- Po oříznutí nesmí obsahovat řídicí znaky, například zalomení řádku nebo tabulátor uvnitř názvu. Zalomení a tabulátory na okrajích se tiše odstraní.
- Délka se měří stejně jako u názvu akce (`String.length()` v Javě, v JavaScriptu `title.length`): většina emoji se počítá jako 2 znaky, složená emoji (např. rodina) i jako víc. 75 × 🏐 projde, 76 × 🏐 už ne.
- Názvy se mohou opakovat, vlákna rozlišuje ID.

**201 Created**, `Location: /api/v1/groups/42/events/12/discussion/threads/7`:

```json
{ "id": 7, "title": "Doprava", "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-20T17:05:00.123456Z" }
```

Tělo má stejný tvar i hodnoty jako položka v seznamu vláken. **GET samotného vlákna na adrese z `Location` zatím není implementován**; vlákno najdete v seznamu a jeho komentáře na `{Location}/comments`. Nové vlákno nemá žádný komentář.

Opakované odeslání stejného požadavku založí **druhé vlákno**. Frontend by proto měl po dobu zpracování zablokovat odesílací tlačítko.

### Komentáře a odpovědi

**GET** `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments?parentId=&cursor=&size=20` · vyžaduje přihlášení · bez request body.

| Parametr | Kde | Typ | Výchozí | Popis |
|---|---|---|---|---|
| `groupId`, `eventId` | path | integer (int64) | – | skupina a její akce |
| `threadId` | path | integer (int64) | – | ID vlákna z diskuze této akce |
| `parentId` | query | integer (int64) | – | bez něj kořenové komentáře vlákna, s ním přímé odpovědi na daný komentář |
| `cursor` | query | string | – | `nextCursor` z předchozí odpovědi; bez něj (nebo prázdný) se začíná od nejnovějších |
| `size` | query | integer | `20` | 1–100 |

**200 OK:**

```json
{
  "content": [
    {
      "id": 41, "threadId": 7, "parentId": null, "content": "Kde je sraz?",
      "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-20T17:06:00Z", "replyCount": 2
    }
  ],
  "nextCursor": "MTc2N…"
}
```

- Komentáře jsou na všech úrovních od nejnovějších podle času vzniku, při shodě podle ID. Frontend si je může otočit.
- `replyCount` je počet **přímých** platných odpovědí, ne celé větve.
- Neplatný komentář se ve výpisu nenabízí a do `replyCount` se nepočítá, takže se k jeho větvi z výpisu nedá dostat. Kontroluje se ale jen přímý rodič (`parentId`), ne všichni předci: kdo zná ID odpovědi hlouběji pod neplatným komentářem a smí diskuzi číst, její odpovědi načte.
- `nextCursor` je `null`, když starší komentáře na dané úrovni už nejsou.
- Vlákno bez komentářů vrací `content: []` a `nextCursor: null`.

### Přidání komentáře

**POST** `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` · vyžaduje přihlášení a CSRF · JSON.

```json
{ "content": "Kde je sraz?" }
```

Vytvoří **samostatný komentář**, ne odpověď na jiný. Tělo je JSON objekt s jediným polem `content`. Autora, čas, vlákno i platnost určuje server. Neznámá pole se odmítají `400`, a to včetně `parentId` (i s hodnotou `null`): zamýšlená odpověď se tak omylem neuloží jako samostatný komentář. Odpovídá se na [vlastní adrese](#odpověď-na-komentář).

Pravidla textu:

- Server ořízne bílé znaky na začátku a na konci a takto upravený text uloží.
- Po oříznutí musí mít 1–2000 znaků a aspoň jeden viditelný znak. Délka se měří stejně jako u názvu vlákna (`content.length` v JavaScriptu).
- Uvnitř textu může být zalomení řádku a tabulátor, jiné řídicí znaky ne.
- Text je prostý. HTML ani Markdown se nevyhodnocují a server je neodstraňuje.

**201 Created:**

```json
{
  "id": 41, "threadId": 7, "parentId": null, "content": "Kde je sraz?",
  "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-20T17:06:00.123456Z", "replyCount": 0
}
```

Tělo má stejný tvar i hodnoty jako položka v seznamu komentářů, frontend ho proto může přidat na začátek seznamu bez nového načtení. Hlavička `Location` se neposílá, protože jeden komentář zatím nejde načíst zvlášť. Komentář se hned vrací v `GET` na stejné adrese.

Opakované odeslání stejného požadavku přidá **druhý komentář**. Frontend by měl po dobu zpracování zablokovat odesílací tlačítko a při chybě ponechat rozepsaný text. Když po odeslání vyprší spojení, není jisté, jestli se komentář uložil; před dalším pokusem je dobré seznam znovu načíst.

### Odpověď na komentář

**POST** `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments/{commentId}/replies` · vyžaduje přihlášení a CSRF · JSON.

```json
{ "content": "U haly" }
```

`commentId` je komentář, na který se odpovídá. Musí být platný a patřit do vlákna `threadId`, jinak `404 Comment not found`. Může to být i odpověď: hloubka není omezená a nová odpověď se vždy zařadí pod přesně zadaný komentář, ne pod začátek větve.

Pravidla textu i odmítání neznámých polí jsou stejná jako u [přidání komentáře](#přidání-komentáře). `parentId` se v těle neposílá, i se správnou hodnotou vrátí `400`.

**201 Created:**

```json
{
  "id": 42, "threadId": 7, "parentId": 41, "content": "U haly",
  "author": { "id": 5, "displayName": "Jana" }, "createdAt": "2026-12-20T17:10:00.123456Z", "replyCount": 0
}
```

Tělo má stejný tvar i hodnoty jako položka v `GET …/comments?parentId=41`, kde se odpověď hned vrací jako první. Frontend ji může přidat na začátek rozbalené větve a u komentáře 41 zvýšit `replyCount` o jedna. `Location` se neposílá. Opakované odeslání přidá **druhou odpověď**, platí tedy totéž doporučení jako u komentáře.

Když rozepsanou odpověď předběhne zneplatnění komentáře, přijde `404 Comment not found` a nic se neuloží. Dřívější odpovědi se zneplatněním rodiče nemažou, jen se přestanou nabízet ve výpisu. Kontroluje se jen přímý rodič, ne všichni předci: na platnou odpověď pod neplatným komentářem jde odpovědět (`201`), ale z výpisu se k ní nedá dostat. Může se to stát, když má uživatel větev ještě rozbalenou.

### Načítání po úrovních krok za krokem

Komentáře se nenačítají jako celý strom, ale po jedné úrovni. Odpověď se tak nikdy nenačte bez svého rodiče, hloubka není omezená a velikost jedné odpovědi serveru má strop `size`.

1. `GET …/events/12/discussion` → seznam vláken.
2. Uživatel otevře vlákno 7: `GET …/discussion/threads/7/comments` → kořenové komentáře. Komentář 41 má `replyCount: 2`, frontend u něj nabídne „zobrazit odpovědi (2)“.
3. Uživatel odpovědi rozbalí: `GET …/threads/7/comments?parentId=41` → přímé odpovědi na komentář 41, každá se svým `replyCount`.
4. Pro hlubší úroveň se krok 3 opakuje s `parentId` příslušné odpovědi.
5. Starší komentáře téže úrovně: stejný požadavek se stejným `threadId` a `parentId` a s `cursor` = `nextCursor` z poslední odpovědi. Opakuje se, dokud `nextCursor` není `null`.

### Zacházení s kurzorem

- Kurzor je **neprůhledný řetězec**: klient ho nevykládá, neskládá ani neupravuje, jen ho pošle zpět (v URL, kódování je URL-safe).
- Patří k jednomu seznamu: posílá se se stejným `threadId` a `parentId`. Každá rozbalená větev má vlastní `nextCursor`.
- Nové komentáře přidané mezi dvěma stránkami nezpůsobí duplicity ani vynechání starších; uvidí se po novém načtení od začátku (bez `cursor`).
- Kurzor nenese žádné oprávnění: přístup, vlákno i rodič se ověřují při každém požadavku znovu.

### Živé aktualizace

**GET** `/api/v1/groups/{groupId}/events/{eventId}/discussion/stream` · vyžaduje přihlášení · bez CSRF a bez request body.

Odpověď `200` s `Content-Type: text/event-stream` zůstane otevřená a server do ní posílá nové komentáře a odpovědi ze všech vláken akce (Server-Sent Events). Prohlížeč ji čte přes vestavěný `EventSource`. Když stream skončí nebo vypadne síť, připojí se sám znovu; když server připojení odmítne, vzdá to (viz níže). Otevřít stream smí ten, kdo smí diskuzi číst; akce bez diskuze ho otevře také, jen nic nepřijde. `HEAD` na tuto adresu vrací `405`.

| Událost (`event:`) | Kdy | `data:` |
|---|---|---|
| `ready` | server už nové komentáře zachytává | `{}` |
| `COMMENT_CREATED` | uložil se samostatný komentář | zpráva níže, `comment.parentId` je `null` |
| `REPLY_CREATED` | uložila se odpověď | zpráva níže, `comment.parentId` je přímý rodič |

```text
event:ready
data:{}

event:REPLY_CREATED
data:{"type":"REPLY_CREATED","context":{"type":"EVENT","eventId":12,"discussionId":5},"comment":{"id":43,"threadId":7,"parentId":41,"content":"U haly","author":{"id":8,"displayName":"Jana"},"createdAt":"2026-12-30T17:09:00Z","replyCount":0}}

:keep-alive
```

`comment` má stejný tvar i hodnoty jako položka v `GET …/comments`. Řádek `:keep-alive` chodí každých 15 sekund, `EventSource` ho ignoruje.

**Postup na frontendu:**

1. Otevřít stream.
2. Po **každé** události `ready`, tedy i po opětovném připojení, načíst diskuzi a rozbalené úrovně přes REST. Co se uložilo během výpadku, stream zpětně nepošle.
3. Příchozí komentář zařadit podle `comment.id`. Známé ID jen přepsat: stejný komentář může přijít streamem, v odpovědi `201` i z REST, a autor dostává i své vlastní. Výsledek REST se s už přijatými komentáři **slučuje**, nenahrazuje je; mohl vzniknout dřív než ony.
4. U nové odpovědi zvýšit `replyCount` komentáře `parentId` o jedna, ale jen když její ID ještě neznáme. U nerozbalené větve je číslo do dalšího načtení orientační: odpověď uloženou těsně před načtením už server započítal, a zpráva o ní může přijít až potom.
5. Na trvalý konec streamu reagovat podle bodu „`EventSource` se po odmítnutí sám nepřipojí“.
6. Při odchodu z diskuze zavolat `close()`.

```js
const stream = new EventSource(`/api/v1/groups/${groupId}/events/${eventId}/discussion/stream`);
stream.addEventListener('ready', reloadDiscussion);
for (const type of ['COMMENT_CREATED', 'REPLY_CREATED']) {
  stream.addEventListener(type, event => mergeComment(JSON.parse(event.data).comment));
}
stream.addEventListener('error', () => {
  if (stream.readyState === EventSource.CLOSED) {
    checkDiscussionAndReopen(); // GET …/discussion rozhodne, jestli skončit, nebo to po prodlevě zkusit znovu
  }
});
```

- **Pořadí zpráv není zaručené.** Odpověď může předběhnout svůj komentář a při souběhu může zpráva přijít i před `ready`. Řadí se podle `createdAt` a `id` jako ve výpisu; komentář bez načteného rodiče se neztratí, obsahuje ho další načtení.
- **Nová vlákna se neposílají.** Neznámé `threadId` znamená, že má frontend znovu načíst seznam vláken.
- **Stream končí nejpozději po 10 minutách**, dál při odhlášení a obnově hesla (všechny streamy uživatele, i v jiných prohlížečích), při restartu serveru, při přetížení a při ztrátě přístupu. Právo číst se ověřuje před každým komentářem: kdo ho už nemá, komentář nedostane a stream mu skončí. Důvod konce se neposílá.
- **`EventSource` se po odmítnutí sám nepřipojí.** Znovu to zkouší jen po konci streamu nebo výpadku sítě. Jakákoli odpověď jiná než `200`, tedy i `500` při výpadku databáze nebo `502` od proxy při nasazení, ho ukončí natrvalo: přijde `error`, `readyState` je `CLOSED` a stavový kód se nedozví. Frontend proto zavolá `GET …/discussion`: při `401`, `403` a `404` skončí, při `5xx` nebo chybě sítě po prodlevě otevře nový `EventSource`.
- Stačí **jeden stream na otevřenou diskuzi**. Přes HTTP/1.1 má prohlížeč jen asi 6 souběžných spojení na server, společných pro všechny karty.
- Reverzní proxy nesmí odpověď této cesty ukládat do bufferu, jinak by zprávy chodily se zpožděním.

### Chyby

| Stav | `title` | Kdy | `detail` |
|---|---|---|---|
| **400** | `Invalid discussion request` | `groupId`, `eventId`, `threadId`, `commentId` nebo `parentId` není číslo | `Identifiers must be numbers.` |
| **400** | `Invalid discussion request` | `page` nebo `size` není číslo | `Paging parameters must be numbers.` |
| **400** | `Invalid discussion request` | `size` mimo 1–100 | `Page size must be between 1 and 100.` |
| **400** | `Invalid discussion request` | záporné `page` | `Page must not be negative.` |
| **400** | `Invalid discussion request` | příliš velké `page` (offset `page * size` přesahuje rozsah int) | `Page is too large.` |
| **400** | `Invalid discussion request` | poškozený `cursor` | `Cursor is invalid.` |
| **400** | `Invalid discussion request` | založení vlákna, přidání komentáře nebo odpověď: tělo chybí, není platný JSON objekt, `title` nebo `content` je objekt nebo pole, nebo je v těle neznámé pole | `Request body is invalid.` |
| **400** | `Invalid discussion request` | založení vlákna: `title` chybí nebo je `null` | `Thread title is required.` |
| **400** | `Invalid discussion request` | založení vlákna: název je prázdný nebo nemá viditelný znak | `Thread title must not be blank.` |
| **400** | `Invalid discussion request` | založení vlákna: název obsahuje řídicí znaky | `Thread title must not contain control characters.` |
| **400** | `Invalid discussion request` | založení vlákna: název je delší než 150 znaků | `Thread title is too long.` |
| **400** | `Invalid discussion request` | přidání komentáře nebo odpověď: `content` chybí nebo je `null` | `Comment content is required.` |
| **400** | `Invalid discussion request` | přidání komentáře nebo odpověď: text je prázdný nebo nemá viditelný znak | `Comment content must not be blank.` |
| **400** | `Invalid discussion request` | přidání komentáře nebo odpověď: text obsahuje jiné řídicí znaky než zalomení řádku a tabulátor | `Comment content must not contain control characters.` |
| **400** | `Invalid discussion request` | přidání komentáře nebo odpověď: text je delší než 2000 znaků | `Comment content is too long.` |
| **401** | – | uživatel není přihlášen | bez těla |
| **403** | – | založení vlákna, přidání komentáře nebo odpověď bez platného CSRF tokenu, i když uživatel není přihlášen | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | `User account not active` | účet přihlášeného uživatele už není `ACTIVE` | přesné znění nezaručujeme |
| **403** | `Operation not allowed` | nečlen veřejné skupiny čte | `You are not allowed to read this discussion.` |
| **403** | `Operation not allowed` | nečlen veřejné skupiny zakládá vlákno, přidává komentář nebo odpovídá | `You are not allowed to contribute to this discussion.` |
| **404** | `Group not found` | skupina neexistuje, je neplatná, nebo je soukromá a uživatel v ní není | `Group not found.` |
| **404** | `Event not found` | akce neexistuje, je neplatná, nebo patří jiné skupině | `Event not found.` |
| **404** | `Discussion not found` | akce nemá platnou diskuzi (jen založení vlákna) | `Discussion not found.` |
| **404** | `Thread not found` | vlákno neexistuje, je neplatné, nebo nepatří do platné diskuze této akce (čtení, přidání komentáře i odpověď) | `Thread not found.` |
| **404** | `Comment not found` | komentář, jehož odpovědi se čtou (`parentId`) nebo na který se odpovídá (`commentId`), neexistuje, je neplatný, nebo patří jinému vláknu | `Comment not found.` |

Chyby mají formát `ProblemDetail`, texty neobsahují zaslané hodnoty. Otevření streamu se odmítá stejně jako čtení diskuze, i když požadavek posílá `Accept: text/event-stream`.

**Pořadí kontrol při čtení** (záměrné): přihlášení → tvar parametrů → aktivní účet → skupina a členství → akce → diskuze → vlákno → rodič → obsah. Nečlen proto dostane stejnou odpověď pro existující i neexistující akci. Účet, který přestal být aktivní, obvykle odmítne už bezpečnostní filtr aplikace ještě před kontrolou parametrů; stav i `title` jsou stejné.

**Pořadí kontrol při založení vlákna, přidání komentáře a odpovědi:**

1. CSRF token (`403` bez `ProblemDetail`, i pro nepřihlášeného);
2. přihlášení (`401`);
3. aktivní účet v session (`403 User account not active`);
4. tvar požadavku: ID jsou čísla; tělo existuje, je to JSON objekt, `title` nebo `content` není objekt ani pole a žádné další pole v těle není (`400`);
5. přístup: účet → skupina a členství → akce (`403` / `404`);
6. název nebo text, včetně chybějícího nebo `null` (`400`);
7. u vlákna diskuze akce (`404 Discussion not found`), u komentáře a odpovědi vlákno v diskuzi této akce (`404 Thread not found`), u odpovědi pak ještě komentář v tomto vlákně (`404 Comment not found`).

Chybějící `title` nebo `content` se tedy hlásí až po kontrole přístupu: nečlen, který pošle `{}` nebo neplatnou hodnotu, dostane stejnou odpověď jako s platnou a nezjistí, jestli akce, vlákno nebo komentář existuje.

### Upozornění pro frontend

`content` komentáře, `title` vlákna, `eventTitle` i `displayName` jsou **nedůvěryhodný text od uživatelů**. API je vrací tak, jak jsou uložené, bez escapování a bez odstraňování HTML. Vykreslujte je jako prostý text (v Reactu běžné `{comment.content}`), nikdy přes `dangerouslySetInnerHTML` ani `innerHTML`.

## 17. Diskuze skupiny (US-07-06 až US-07-08)

Domluva, která se týká celé skupiny a ne konkrétní akce. Diskuze vzniká spolu se skupinou. Přes API ji jde **číst**, **založit v ní vlákno**, **přidat komentář** a **odpovědět**. Živé aktualizace (US-07-09) ještě neexistují: nové příspěvky ostatních se objeví až po novém načtení a stream akce je neobsahuje.

Číst i psát smí jen **aktuální člen skupiny**, všechny role stejně. Viditelnost `PUBLIC`, účast na akci skupiny ani členství v jiné skupině právo nedává. Ověřuje se znovu při každém požadavku, tedy i u každé další stránky a u každé odpovědi z dříve otevřeného formuláře.

Diskuzi určuje jen skupina v adrese. Vlákna akcí se v ní nikdy neobjeví a vlákno akce nejde otevřít přes adresu skupiny ani naopak (`404 Thread not found`).

### Diskuze skupiny a seznam vláken

**GET** `/api/v1/groups/{groupId}/discussion?page=0&size=20` · vyžaduje přihlášení · bez request body. Parametry `page` (≥ 0) a `size` (1–100) stránkují vlákna.

**200 OK:**

```json
{
  "groupId": 42,
  "discussionId": 9,
  "threads": {
    "content": [
      { "id": 8, "title": "Společné vybavení", "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-30T17:05:00.123456Z" }
    ],
    "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
  }
}
```

Vlákna mají stejný tvar i řazení jako u [diskuze akce](#diskuze-a-seznam-vláken), tedy od nejnovějších. Že jde o diskuzi skupiny, pozná frontend podle `groupId` místo `eventId`; název skupiny vrací její detail.

Skupina bez platné diskuze (vznikla dřív, než se diskuze začala zakládat spolu se skupinou) vrátí `200` s `discussionId: null` a prázdným seznamem. Prázdná diskuze má `discussionId` číselné. Čtení diskuzi nezakládá.

### Komentáře a odpovědi ve vlákně skupiny

**GET** `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments?parentId=&cursor=&size=20` · vyžaduje přihlášení · bez request body.

Parametry, tvar odpovědi, [načítání po úrovních](#načítání-po-úrovních-krok-za-krokem) i [zacházení s kurzorem](#zacházení-s-kurzorem) jsou stejné jako u [komentářů akce](#komentáře-a-odpovědi), liší se jen adresa.

### Chyby při čtení diskuze skupiny

| Stav | `title` | Kdy | `detail` |
|---|---|---|---|
| **400** | `Invalid discussion request` | ID, stránkování nebo kurzor nejsou v pořádku | stejné texty jako u [diskuze akce](#chyby) |
| **401** | – | uživatel není přihlášen | bez těla |
| **403** | `User account not active` | účet přihlášeného uživatele už není `ACTIVE` | přesné znění nezaručujeme |
| **403** | `Operation not allowed` | nečlen veřejné skupiny | `You are not allowed to read this discussion.` |
| **404** | `Group not found` | skupina neexistuje, je neplatná, nebo je soukromá a uživatel v ní není | `Group not found.` |
| **404** | `Thread not found` | vlákno neexistuje, je neplatné, nebo nepatří do platné diskuze této skupiny | `Thread not found.` |
| **404** | `Comment not found` | komentář z `parentId` neexistuje, je neplatný, nebo patří jinému vláknu | `Comment not found.` |

**Pořadí kontrol:** přihlášení → tvar parametrů → aktivní účet → skupina a členství → diskuze → vlákno → rodič → obsah. Nečlen tak dostane stejnou odpověď pro existující i neexistující vlákno. Účet, který přestal být aktivní, obvykle odmítne už bezpečnostní filtr ještě před kontrolou parametrů.

Když uživatel o přístup přijde, další požadavek skončí `403` nebo `404 Group not found`. Frontend by měl dříve načtený obsah diskuze skrýt a dál ho nenačítat.

Texty jsou i tady **nedůvěryhodné** a vykreslují se jako prostý text, viz [upozornění pro frontend](#upozornění-pro-frontend).

### Založení vlákna skupiny

**POST** `/api/v1/groups/{groupId}/discussion/threads` · vyžaduje přihlášení a CSRF · JSON.

```json
{ "title": "Společné vybavení" }
```

**201 Created**, `Location: /api/v1/groups/42/discussion/threads/8`:

```json
{ "id": 8, "title": "Společné vybavení", "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-30T17:05:00.123456Z" }
```

Tělo požadavku, pravidla názvu, tvar odpovědi i opakované odeslání jsou stejné jako u [vlákna akce](#založení-vlákna). Diskuzi určuje jen skupina v adrese; `discussionId`, `eventId` ani jiné další pole se v těle nepřijímá (`400`).

Člen odebraný při rozepsaném formuláři dostane chybu; frontend by měl zadaný název ponechat.

| Stav | `title` | Kdy | `detail` |
|---|---|---|---|
| **400** | `Invalid discussion request` | `groupId` není číslo | `Identifiers must be numbers.` |
| **400** | `Invalid discussion request` | tělo chybí, není platný JSON objekt, `title` je objekt nebo pole, nebo je v těle neznámé pole | `Request body is invalid.` |
| **400** | `Invalid discussion request` | neplatný název | stejné texty jako u [vlákna akce](#chyby) (`Thread title …`) |
| **401** | – | uživatel není přihlášen | bez těla |
| **403** | – | chybí platný CSRF token, i když uživatel není přihlášen | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | `User account not active` | účet přihlášeného uživatele už není `ACTIVE` | přesné znění nezaručujeme |
| **403** | `Operation not allowed` | nečlen veřejné skupiny | `You are not allowed to contribute to this discussion.` |
| **404** | `Group not found` | skupina neexistuje, je neplatná, nebo je soukromá a uživatel v ní není | `Group not found.` |
| **404** | `Discussion not found` | skupina nemá platnou diskuzi, protože vznikla dřív, než se diskuze začala zakládat spolu se skupinou | `Discussion not found.` |

**Pořadí kontrol:** CSRF → přihlášení → aktivní účet v session → tvar požadavku → účet, skupina a členství → název → diskuze. Nečlen tak dostane stejnou odpověď bez ohledu na to, jaký název pošle.

### Přidání komentáře a odpovědi ve skupině

| Co | Adresa (**POST**, přihlášení a CSRF, JSON) |
|---|---|
| Samostatný komentář | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments` |
| Odpověď na `commentId` | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments/{commentId}/replies` |

```json
{ "content": "Kdo vezme míče?" }
```

**201 Created** bez hlavičky `Location`:

```json
{
  "id": 51, "threadId": 8, "parentId": null, "content": "Kdo vezme míče?",
  "author": { "id": 3, "displayName": "Petr" }, "createdAt": "2026-12-31T17:06:00.123456Z", "replyCount": 0
}
```

U odpovědi je `parentId` rovno `commentId` z adresy. Pravidla textu, tvar odpovědi, zařazení do seznamu, hloubka i opakované odeslání jsou stejné jako u [komentáře](#přidání-komentáře) a [odpovědi](#odpověď-na-komentář) akce, liší se jen adresa. Tělo smí obsahovat jen `content`; `parentId` ani jiné pole se nepřijímá (`400`).

Odpověď, jejíž komentář mezitím přestal platit, se odmítne a **neuloží se ani jako samostatný komentář**. Člen odebraný při rozepsaném formuláři dostane chybu; frontend by měl text ponechat.

| Stav | `title` | Kdy | `detail` |
|---|---|---|---|
| **400** | `Invalid discussion request` | `groupId`, `threadId` nebo `commentId` není číslo | `Identifiers must be numbers.` |
| **400** | `Invalid discussion request` | tělo chybí, není platný JSON objekt, `content` je objekt nebo pole, nebo je v těle neznámé pole | `Request body is invalid.` |
| **400** | `Invalid discussion request` | neplatný text | stejné texty jako u [komentáře akce](#chyby) (`Comment content …`) |
| **401** | – | uživatel není přihlášen | bez těla |
| **403** | – | chybí platný CSRF token, i když uživatel není přihlášen | bez `ProblemDetail`; tělo generuje Spring Security / Spring Boot |
| **403** | `User account not active` | účet přihlášeného uživatele už není `ACTIVE` | přesné znění nezaručujeme |
| **403** | `Operation not allowed` | nečlen veřejné skupiny | `You are not allowed to contribute to this discussion.` |
| **404** | `Group not found` | skupina neexistuje, je neplatná, nebo je soukromá a uživatel v ní není | `Group not found.` |
| **404** | `Thread not found` | vlákno neexistuje, je neplatné, nebo nepatří do platné diskuze této skupiny | `Thread not found.` |
| **404** | `Comment not found` | jen odpověď: komentář `commentId` neexistuje, je neplatný, nebo patří jinému vláknu | `Comment not found.` |

**Pořadí kontrol:** CSRF → přihlášení → aktivní účet v session → tvar požadavku → účet, skupina a členství → text → diskuze a vlákno → komentář, na který se odpovídá. Nečlen tak dostane stejnou odpověď bez ohledu na text i na to, jestli vlákno nebo komentář existuje.

Čtení jen pro aktivní členy, vznik diskuze spolu se skupinou, skrývání neplatných komentářů, neomezená hloubka odpovědí a pravidla názvu i textu jsou **předběžné**, dokud je tým nepotvrdí v KAN-481.

## Typický scénář pro frontend a API testy

1. `POST /api/v1/users` → `201` a nový účet `ACTIVE`.
2. `GET /api/v1/auth/csrf` → `200`; uložit `headerName` a `token` a zachovat cookie.
3. `POST /api/v1/auth/login` jako **form-urlencoded** s CSRF → `204`; zachovat session cookie.
4. `GET /api/v1/auth/session` → `200`, aktuální `login`.
5. `GET /api/v1/users/me` → `200`, aktuální uživatel bez hesla.
6. `PATCH /api/v1/users/me` jako JSON s CSRF → `200`, upravený profil.
7. `GET /api/v1/users/me/history?page=0&size=20` → `200`, historie obsahuje změnu.
8. `POST /api/v1/groups` jako JSON s CSRF → `201`, vlastní skupina s `id` a `Location`.
9. `GET` na URL z `Location` → `200`, detail skupiny s `myRole` = `OWNER`, zakladatelem v `members` a `version`.
10. `PATCH` na stejnou URL jako JSON s CSRF a s `version` z detailu → `200`, upravená skupina s novou `version`.
11. `POST` na `{URL skupiny}/members` s loginem jiného registrovaného uživatele a s CSRF → `201`, detail skupiny s novým členem.
12. `GET /api/v1/users/me/groups` → `200`, skupina je v přehledu s `myRole` = `OWNER`.
13. `GET /api/v1/groups/{groupId}/events/{eventId}/discussion` pro akci založenou podle sekce „Vytvoření jednorázové sportovní akce“ → `200` s číselným `discussionId` a prázdným seznamem vláken.
14. `POST` na `…/discussion/threads` téže akce s `{ "title": "Doprava" }` a s CSRF → `201`, nové vlákno s `Location`; opakovaný `GET` diskuze ho obsahuje.
15. `POST` na `{Location vlákna}/comments` s `{ "content": "Kde je sraz?" }` a s CSRF → `201`, nový komentář s `parentId` = `null`; `GET` na stejné adrese ho vrací jako první.
16. `POST` na `{Location vlákna}/comments/{id komentáře}/replies` s `{ "content": "U haly" }` a s CSRF → `201`, `parentId` = ID komentáře; `GET {Location vlákna}/comments?parentId={id komentáře}` odpověď vrací a komentář má `replyCount` = 1.
17. `POST` na `{URL skupiny}/discussion/threads` s `{ "title": "Vybavení" }` a s CSRF → `201`, nové vlákno v diskuzi skupiny s `Location`.
18. `GET {URL skupiny}/discussion` → `200`, číselné `discussionId` a v seznamu jen vlákno z předchozího kroku, žádné z akce; `GET {Location vlákna skupiny}/comments` → `200` a prázdný seznam.
19. `POST` na `{Location vlákna skupiny}/comments` s `{ "content": "Kdo vezme míče?" }` a s CSRF → `201`, `parentId` = `null`; `POST` na `{Location vlákna skupiny}/comments/{id komentáře}/replies` s `{ "content": "Já" }` a s CSRF → `201`, `parentId` = ID komentáře. `GET {Location vlákna skupiny}/comments` pak vrací komentář s `replyCount` = 1.
20. `DELETE` na `{URL skupiny}/members/{userId}` přidaného člena s CSRF → `200`, detail skupiny bez odebraného člena a s `version` zvýšenou o jedna.
21. `POST /api/v1/auth/logout` s CSRF → `204`; opakovaný `GET /api/v1/auth/session` → `401`.

## Údržba dokumentace

Dokumentaci API (`REST_API.md` a `openapi.yaml`) udržovat verzovanou spolu s backendovým kódem. V PR měnícím REST API musí být aktualizována obě místa, testy a případně README modulu. V budoucnu lze zavést `springdoc-openapi` a generovat část specifikace automaticky; aktuálně není součástí projektového kódu. V případě rozporu do jeho odstranění rozhoduje skutečná implementace a integrační testy, nikoli tento dokument.
