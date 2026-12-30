# sportmeet-discussion

## Účel modulu

`sportmeet-discussion` vlastní diskuze, jejich vlákna a komentáře. Aktuální implementace pokrývá **čtení diskuze u sportovní akce** (US-07-01), **zakládání vláken** (US-07-02), **přidávání komentářů** (US-07-03) a **odpovídání na ně** (US-07-04): člen skupiny vidí vlákna, komentáře a odpovědi k danému termínu, může založit nové vlákno, napsat do něj komentář a odpovědět na komentář nebo na jinou odpověď. Diskuze akce vzniká spolu s akcí. Jde o organizační domluvu pod akcí, ne o plnohodnotný chat.

Skupiny, akce a uživatele modul nevlastní a ptá se na ně jen přes veřejné kontrakty jejich modulů. Autentizaci session zajišťuje `sportmeet-app`.

## Struktura a vrstvy

Základní package: `cz.osu.sportmeet.discussion`.

```text
src/
├── main/java/cz/osu/sportmeet/discussion/
│   ├── api/                        # REST controller, mapování DTO a HTTP chyb
│   │   └── dto/                    # CreateThreadRequest, CreateCommentRequest, EventDiscussionResponse, …
│   ├── application/                # DiscussionFacade(Impl), EventDiscussionAccess, EventDiscussionCreator,
│   │   │                           # ThreadTitle, CommentContent, CommentCursor
│   │   ├── dto/                    # EventDiscussion, EventWriteAccess, ThreadSummary, CommentView, CommentPage
│   │   └── exception/              # Aplikační výjimky
│   └── persistence/
│       ├── entity/                 # Discussion, DiscussionThread, DiscussionComment
│       ├── repository/             # Spring Data repository, ReplyCount
│       └── schema/                 # Názvy databázových objektů
└── test/java/.../discussion/       # Unit testy přístupu, fasády, vzniku diskuze, názvu, textu, kurzoru, entit a mapování
```

| Vrstva | Odpovědnost |
|---|---|
| `api` | HTTP endpointy, převod odpovědi (časy v UTC) a mapování chyb na `ProblemDetail` |
| `application` | Kontrola stránkování, kurzoru, názvu vlákna a textu komentáře, oprávnění ke čtení a zápisu, transakce, vznik diskuze s akcí, skládání odpovědi |
| `persistence` | Entity, repository a databázové názvy |

Balíček `domain` modul zatím nemá: diskuze ani vlákna zatím nemají vlastní stavy a přechody mezi nimi.

Entity na sebe neodkazují přes JPA vazby, drží jen ID, takže nehrozí nechtěné načtení celého stromu komentářů.

## REST API

| Metoda | Endpoint | Účel |
|---|---|---|
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion` | Diskuze akce a stránka vláken (`page`, `size`) |
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | Jedna úroveň komentářů vlákna (`parentId`, `cursor`, `size`) |
| `POST` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads` | Založení vlákna (`title`), `201` s `Location` |
| `POST` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | Přidání samostatného komentáře (`content`), `201` |
| `POST` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments/{commentId}/replies` | Odpověď na komentář `commentId` (`content`), `201` |

Všechny vyžadují přihlášení (session cookie `SESSION`). CSRF token potřebují jen `POST`. `size` je 1–100, výchozí 20. Příklady odpovědí, chybové stavy a pokyny pro frontend jsou v [REST API dokumentaci](../docs/REST_API.md) (sekce 16), strojový kontrakt v [OpenAPI specifikaci](../docs/openapi.yaml).

## Kdo smí číst a psát

Pravidla jsou na **jednom místě**, v `application.EventDiscussionAccess`: čtecí endpointy volají `requireReadAccess(login, groupId, eventId)`, založení vlákna, přidání komentáře a odpověď `requireWriteAccess(login, groupId, eventId)`. Volají se při každém požadavku ještě před načtením diskuze a nic se necachuje.

Dnes mají obě metody stejné podmínky i pořadí kontrol. Oddělené jsou schválně, aby šlo pravidlo pro zápis změnit (například u zrušené akce) bez dopadu na čtení. Zápisová metoda navíc vrací ID uživatele, ze kterého je autor vlákna nebo komentáře.

Skupina se při zápisu **nezamyká** a její `VERSION` se nemění, takže souběžné příspěvky si nepřekážejí ani nevyvolají konflikt u úprav skupiny. Cena: člen odebraný přesně ve chvíli, kdy se jeho vlákno nebo komentář ukládá, ho ještě může přidat. Vlákno se při přidání komentáře nebo odpovědi nezamyká také, protože ho zatím nic nezneplatňuje; až taková operace vznikne, je potřeba souběh posoudit znovu. Komentář, na který se odpovídá, se naopak zamyká (viz [Odpověď na komentář](#odpověď-na-komentář)).

| Krok | Výsledek při neúspěchu |
|---|---|
| Aktivní účet | `403 User account not active` |
| Aktuální členství ve skupině (všechny role stejně) | nečlen veřejné skupiny `403 Operation not allowed` (text se liší pro čtení a zápis); nečlen soukromé, neexistující nebo neplatná skupina `404 Group not found` |
| Platná akce patřící této skupině (na stavu akce nezáleží) | `404 Event not found` |

Vlákno se pak hledá vždy spolu s ID diskuze této akce a rodičovský komentář spolu s ID vlákna, takže ID odjinud neotevřou cizí obsah a komentář nejde zapsat do vlákna jiné akce ani skupiny. Skupinová diskuze se těmito endpointy nevrací.

## Přidání komentáře

`DiscussionFacade.createComment` ověří postupně přístup, text a vlákno a pak uloží komentář bez rodiče (`PARENT_ID` je `NULL`). Text kontroluje `CommentContent`; na rozdíl od názvu vlákna povoluje zalomení řádku a tabulátor. HTML se neodstraňuje ani neescapuje, ukládá se jako obyčejný text.

Tělo smí obsahovat jen `content`. `parentId` se odmítne jako každé neznámé pole, aby se zamýšlená odpověď tiše neuložila jako samostatný komentář. Odpovídání má vlastní operaci. Odpověď `201` nemá hlavičku `Location`, protože jeden komentář zatím nejde načíst zvlášť.

## Odpověď na komentář

`DiscussionFacade.createReply` ověří postupně přístup, text, vlákno a rodiče a pak uloží komentář s vyplněným `PARENT_ID`. Pravidla přístupu i textu jsou stejná jako u samostatného komentáře.

- **Rodiče určuje jen URL.** Bez něj se odpověď nedá poslat, takže z ní omylem nevznikne samostatný komentář. Tělo smí obsahovat jen `content`.
- **Rodič** musí být platný komentář téhož vlákna, jinak `404 Comment not found`. Může to být i odpověď; ukládá se vždy bezprostřední rodič, ne začátek větve, a hloubka není omezená. Vlákno si nová odpověď bere od rodiče (`DiscussionComment.createReply`). Kontroluje se jen přímý rodič, ne jeho předci.
- **Zámek.** Rodič se čte se sdíleným zámkem (`findValidForReply`, `PESSIMISTIC_READ`, v PostgreSQL `FOR SHARE`), aby ho nikdo nezneplatnil mezi kontrolou a uložením odpovědi. Složený cizí klíč to nezajistí, protože hlídá jen existenci a vlákno. Zámek je sdílený, takže souběžné odpovědi na stejný komentář na sebe nečekají. Budoucí mazání nebo úprava komentáře na dokončení odpovědi krátce počká.

## Vznik diskuze s akcí

Modul `event` po uložení nové akce zveřejní událost `EventCreated` a `application.EventDiscussionCreator` na ni založí prázdnou diskuzi. Autorem diskuze je autor akce a čas vzniku je stejný.

- Listener je obyčejný synchronní `@EventListener`, takže běží ve **stejné transakci** jako vytvoření akce (`Propagation.MANDATORY`; bez transakce skončí chybou). Když diskuzi nejde uložit, vrátí se zpět i akce.
- `@TransactionalEventListener` se nehodí: ve výchozím nastavení běží až po commitu, kdy už je akce uložená a selhání by ji nechalo bez diskuze.
- Akce vytvořené dřív diskuzi nedostanou (žádná migrace je nedoplňuje). Čtení u nich vrací `discussionId: null`, založení vlákna `404 Discussion not found` a přidání komentáře nebo odpovědi `404 Thread not found`.

## Předběžná rozhodnutí

Body označené „předběžné“ jsou v Jiře otevřená rozhodnutí (**KAN-481**) a tým je má potvrdit. Do té doby podle DoD nelze KAN-455 (oprávnění ke čtení) označit za kompletně hotový. Totéž platí pro zakládání vláken (US-07-02), přidávání komentářů (US-07-03) a odpovědi (US-07-04): kromě těchto rozhodnutí jim chybí přístup přes účast `GOING`, která vznikne až s UC-06.

| Číslo | Téma | Současné chování | Stav |
|---|---|---|---|
| OD-07-02 | Kdo smí číst a psát | Jen aktivní členové skupiny; `PUBLIC` přístup nedává | předběžné |
| OD-07-03 | Bývalý člen s účastí `GOING` | Nečte ani nepíše (účast v kódu zatím neexistuje) | předběžné |
| OD-07-04 | Zrušená a dokončená akce | Číst i psát jde; u neplatné akce ne | předběžné |
| OD-07-16 | Neplatný komentář | Skryje se i s odpověďmi, nepočítá se do `replyCount`; odpovědět na něj nejde, dřívější odpovědi v databázi zůstávají | předběžné |
| OD-07-05 | Vznik diskuze | Ve stejné transakci s vytvořením akce; starší akce ji nemají, GET nic nezakládá | předběžné |
| OD-07-06 | Název vlákna | Ořízne se, 1–150 znaků, aspoň jeden viditelný, bez řídicích znaků; stejné názvy jsou povolené | předběžné |
| OD-07-15 | Opakované odeslání | Založí druhé vlákno nebo přidá druhý komentář či odpověď | neřeší se, dokud tým nerozhodne |
| OD-07-07 | Hloubka odpovědí | Neomezená při čtení i zápisu; případný limit musí hlídat server | limit není schválený |
| OD-07-09 | Text komentáře | Ořízne se, 1–2000 znaků, aspoň jeden viditelný, z řídicích znaků jen zalomení řádku a tabulátor; vrací se jako prostý text, bezpečné vykreslení je na frontendu | návrh |

## Načítání po úrovních a kurzor

Komentáře tvoří strom. Jeden požadavek vrací jednu jeho úroveň: bez `parentId` kořeny vlákna, s `parentId` přímé odpovědi, u každého s `replyCount`. Odpověď se tak nikdy nenačte bez rodiče, hloubka není omezená a stačí jednoduchý dotaz; cenou je, že rozbalení větve je další požadavek.

Jedna stránka potřebuje pevný počet dotazů bez ohledu na svou velikost:

1. `size + 1` komentářů dané úrovně starších než kurzor (řádek navíc jen říká, že existují další);
2. počty odpovědí pro celou stránku jedním dotazem (`GROUP BY PARENT_ID`);
3. jména autorů jedním voláním `findUserSummaries`.

Řadí se od nejnovějších podle `(CREATED_AT, ID)`. **Kurzor** (`CommentCursor`) je čas v mikrosekundách a ID posledního vráceného komentáře v Base64 URL; mikrosekundy odpovídají přesnosti databáze, ID rozhoduje při stejném čase. Na rozdíl od stránkování číslem stránky nový komentář mezi dvěma stránkami nezpůsobí duplicitu. Kurzor nenese žádné oprávnění: přístup, vlákno i rodič se ověřují znovu, podvržený kurzor jen posune začátek v tomtéž seznamu.

U `parentId` se kontroluje jen přímý rodič, ne všichni předci. Kdo zná ID odpovědi hlouběji pod neplatným komentářem a smí diskuzi číst, její odpovědi načte. Až vznikne mazání komentářů, je potřeba to posoudit znovu.

Seznam vláken používá běžné `page`/`size`, protože vláken je u akce málo.

Víc platných diskuzí jedné akce je poškozený stav dat: server žádnou nevybere, zapíše do logu chybu s ID akce a vrátí obecné `500`. Na PostgreSQL tomu brání unikátní index.

## Hranice modulů

Modul závisí na `sportmeet-common`, `sportmeet-user`, `sportmeet-group` a `sportmeet-event`; žádný z nich nezávisí na něm. Cizí moduly používá jen přes balíčky `api`:

| Kontrakt | K čemu |
|---|---|
| `UserLookupFacade` (`user.api.lookup`) | ID aktivního uživatele podle loginu, jména autorů |
| `GroupMembershipLookupFacade` (`group.api.access`) | vztah uživatele ke skupině |
| `EventLookupFacade` (`event.api.access`) | platná akce dané skupiny a její název |
| `EventCreated` (`event.api.lifecycle`) | událost o nové akci, na kterou vzniká diskuze |

Modul `event` o diskuzích nic neví, závislost vede jen směrem z `discussion`.

Ostatní moduly nesmí sahat do vnitřku `discussion`; pravidla hlídá `ArchitectureTest` v `sportmeet-app`.

Tabulky `T_DISCUSSION`, `T_DISCUSSION_THREAD` a `T_DISCUSSION_COMMENT` zakládá migrace `V11__create_discussion.sql`, částečné unikátní indexy `V11_1` (jen PostgreSQL), obě v `sportmeet-app`.

## Testování

- **Unit testy modulu:** pravidla přístupu, fasáda, vznik diskuze (`EventDiscussionCreatorTest`), pravidla názvu (`ThreadTitleTest`) a textu komentáře (`CommentContentTest`), entity, kurzor, mapování odpovědí a chyb.
- **`sportmeet-app` na H2:** `EventThreadCreationHttpTest` (založení vlákna), `EventCommentCreationHttpTest` (přidání komentáře), `EventReplyCreationHttpTest` (odpovědi), `EventDiscussionTransactionTest` (akce se vrátí zpět, když diskuzi nejde uložit), `EventCommentTransactionTest` (komentář i odpověď se vrátí zpět, když operace po uložení selže), `EventCreationHttpTest` (nová akce má jednu diskuzi), `EventDiscussionHttpTest`, `EventDiscussionCommentsHttpTest`, `DiscussionPersistenceTest` a `DiscussionQueryCountTest` (počet SQL dotazů nezávisí na velikosti stránky). Testy čtení vkládají data diskuzí přímo do databáze, protože potřebují přesné časy, neplatné záznamy a odpovědi.
- **PostgreSQL:** `DiscussionPostgresTest` (Testcontainers, 14 testů včetně souběžných vláken, komentářů a odpovědí, zámku na rodiči a rollbacku) potřebuje běžící **Docker**. Bez něj se přeskočí a sestavení projde, proto ve výpisu zkontroluj, jestli opravdu proběhl.

```bash
./mvnw -pl sportmeet-discussion -am test
./mvnw -pl sportmeet-app -am test
```

Na Windows použijte `mvnw.cmd`.

## Co chybí

- úpravy, mazání a moderace;
- detail jednoho vlákna (`GET` na adrese z `Location`);
- doplnění diskuze akcím vytvořeným dřív;
- realtime doručování nových komentářů;
- skupinová diskuze (US-07-06); databáze na ni je připravená, API ne;
- přístup přes účast `GOING` (UC-06).
