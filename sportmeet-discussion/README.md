# sportmeet-discussion

## Účel modulu

`sportmeet-discussion` vlastní diskuze, jejich vlákna a komentáře. Aktuální implementace pokrývá **čtení diskuze u sportovní akce** (US-07-01), **zakládání vláken** (US-07-02), **přidávání komentářů** (US-07-03), **odpovídání na ně** (US-07-04) a **nové komentáře v reálném čase** (US-07-05): člen skupiny vidí vlákna, komentáře a odpovědi k danému termínu, může založit nové vlákno, napsat do něj komentář, odpovědět na komentář nebo na jinou odpověď a v otevřené diskuzi vidí nové příspěvky bez obnovení stránky. Jde o organizační domluvu pod akcí, ne o plnohodnotný chat.

Druhým druhem je **diskuze skupiny** pro témata, která se netýkají konkrétní akce. Člen ji může **číst** (US-07-06), **založit v ní vlákno** (US-07-07) a **přidat komentář nebo odpověď** (US-07-08); živé aktualizace (US-07-09) teprve přijdou. Diskuze akce vzniká spolu s akcí, diskuze skupiny spolu se skupinou.

Skupiny, akce a uživatele modul nevlastní a ptá se na ně jen přes veřejné kontrakty jejich modulů. Autentizaci session zajišťuje `sportmeet-app`.

## Struktura a vrstvy

Základní package: `cz.osu.sportmeet.discussion`.

```text
src/
├── main/java/cz/osu/sportmeet/discussion/
│   ├── api/                        # REST controllery, SSE stream, mapování DTO a HTTP chyb
│   │   ├── access/                 # DiscussionStreamAccess (ukončení streamů), DiscussionStreamAuthentication (platí ještě přihlášení?)
│   │   └── dto/                    # CreateThreadRequest, CreateCommentRequest, EventDiscussionResponse, …
│   ├── application/                # DiscussionFacade(Impl), EventDiscussionAccess, GroupDiscussionAccess,
│   │   │                           # EventDiscussionCreator, GroupDiscussionCreator, ThreadTitle, CommentContent, CommentCursor
│   │   ├── dto/                    # EventDiscussion, GroupDiscussion, EventWriteAccess, ThreadSummary, CommentView, CommentPage
│   │   ├── realtime/               # CommentCreated, DiscussionStreams a jejich vlákna
│   │   └── exception/              # Aplikační výjimky
│   └── persistence/
│       ├── entity/                 # Discussion, DiscussionThread, DiscussionComment
│       ├── repository/             # Spring Data repository, ReplyCount
│       └── schema/                 # Názvy databázových objektů
└── test/java/.../discussion/       # Unit testy přístupu, fasády, vzniku diskuze, názvu, textu, kurzoru, doručování, entit a mapování
```

| Vrstva | Odpovědnost |
|---|---|
| `api` | HTTP endpointy, převod odpovědi (časy v UTC) a mapování chyb na `ProblemDetail` |
| `application` | Kontrola stránkování, kurzoru, názvu vlákna a textu komentáře, oprávnění ke čtení a zápisu, transakce, vznik diskuze s akcí a se skupinou, skládání odpovědi, doručování nových komentářů |
| `persistence` | Entity, repository a databázové názvy |

Balíček `domain` modul zatím nemá: diskuze ani vlákna zatím nemají vlastní stavy a přechody mezi nimi.

Entity na sebe neodkazují přes JPA vazby, drží jen ID, takže nehrozí nechtěné načtení celého stromu komentářů.

## REST API

| Metoda | Endpoint | Účel |
|---|---|---|
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion` | Diskuze akce a stránka vláken (`page`, `size`) |
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | Jedna úroveň komentářů vlákna (`parentId`, `cursor`, `size`) |
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/stream` | Stream nových komentářů a odpovědí (`text/event-stream`) |
| `POST` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads` | Založení vlákna (`title`), `201` s `Location` |
| `POST` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | Přidání samostatného komentáře (`content`), `201` |
| `POST` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments/{commentId}/replies` | Odpověď na komentář `commentId` (`content`), `201` |
| `GET` | `/api/v1/groups/{groupId}/discussion` | Diskuze skupiny a stránka vláken (`page`, `size`) |
| `GET` | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments` | Jedna úroveň komentářů vlákna skupiny (`parentId`, `cursor`, `size`) |
| `POST` | `/api/v1/groups/{groupId}/discussion/threads` | Založení vlákna v diskuzi skupiny (`title`), `201` s `Location` |
| `POST` | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments` | Přidání samostatného komentáře ve skupině (`content`), `201` |
| `POST` | `/api/v1/groups/{groupId}/discussion/threads/{threadId}/comments/{commentId}/replies` | Odpověď na komentář `commentId` ve skupině (`content`), `201` |

Všechny vyžadují přihlášení (session cookie `SESSION`). CSRF token potřebují jen `POST`. `size` je 1–100, výchozí 20. Příklady odpovědí, chybové stavy a pokyny pro frontend jsou v [REST API dokumentaci](../docs/REST_API.md) (sekce 16 a 17), strojový kontrakt v [OpenAPI specifikaci](../docs/openapi.yaml).

## Kdo smí číst a psát

Pravidla diskuze akce jsou na **jednom místě**, v `application.EventDiscussionAccess`: čtecí endpointy volají `requireReadAccess(login, groupId, eventId)`, založení vlákna, přidání komentáře a odpověď `requireWriteAccess(login, groupId, eventId)`. Volají se při každém požadavku ještě před načtením diskuze, u streamu navíc před každým odeslaným komentářem, a nic se necachuje.

Dnes mají obě metody stejné podmínky i pořadí kontrol. Oddělené jsou schválně, aby šlo pravidlo pro zápis změnit (například u zrušené akce) bez dopadu na čtení. Zápisová metoda navíc vrací ID uživatele, ze kterého je autor vlákna nebo komentáře.

Skupina se při zápisu **nezamyká** a její `VERSION` se nemění, takže souběžné příspěvky si nepřekážejí ani nevyvolají konflikt u úprav skupiny. Cena: člen odebraný přesně ve chvíli, kdy se jeho vlákno nebo komentář ukládá, ho ještě může přidat. Vlákno se při přidání komentáře nebo odpovědi nezamyká také, protože ho zatím nic nezneplatňuje; až taková operace vznikne, je potřeba souběh posoudit znovu. Komentář, na který se odpovídá, se naopak zamyká (viz [Odpověď na komentář](#odpověď-na-komentář)).

| Krok | Výsledek při neúspěchu |
|---|---|
| Aktivní účet | `403 User account not active` |
| Aktuální členství ve skupině (všechny role stejně) | nečlen veřejné skupiny `403 Operation not allowed` (text se liší pro čtení a zápis); nečlen soukromé, neexistující nebo neplatná skupina `404 Group not found` |
| Platná akce patřící této skupině (na stavu akce nezáleží) | `404 Event not found` |

Vlákno se pak hledá vždy spolu s ID diskuze této akce a rodičovský komentář spolu s ID vlákna, takže ID odjinud neotevřou cizí obsah a komentář nejde zapsat do vlákna jiné akce ani skupiny. Skupinová diskuze se těmito endpointy nevrací.

### Diskuze skupiny

Pravidla diskuze skupiny mají vlastní třídu `application.GroupDiscussionAccess`: čtení volá `requireReadAccess(login, groupId)`, založení vlákna, komentář i odpověď `requireWriteAccess(login, groupId)`. Obě ověří aktivní účet a aktuální členství se stejnými výsledky jako první dva kroky tabulky výše; akce se neúčastní. Oddělená je schválně: až účast `GOING` přidá právo k diskuzi akce (UC-06), k diskuzi skupiny ho dát nesmí. Použijí ji i živé aktualizace (US-07-09) skupinové diskuze.

Akce a skupina mají ve fasádě **oddělené metody**, aby z volání bylo vždy vidět, o kterou diskuzi jde. Jedna metoda s nepovinným `eventId` by při jeho vynechání tiše otevřela jinou diskuzi. Společné je až to, co přijde po kontrole přístupu a nalezení diskuze:

| Krok | Akce | Skupina |
|---|---|---|
| Přístup | `EventDiscussionAccess` | `GroupDiscussionAccess` |
| Diskuze | `findEventDiscussion` | `findGroupDiscussion` |
| Vlákno uvnitř diskuze | `requireEventThread` | `requireGroupThread` |
| Načtení vláken a komentářů | `threadPage`, `commentPage` | stejné metody |
| Uložení vlákna, komentáře a odpovědi | `storeThread`, `storeComment`, `storeReply` | stejné metody |
| Oznámení nového komentáře | `announced` (událost `CommentCreated`) | zatím žádné, přijde s US-07-09 |

Diskuze skupiny se hledá jen podle ID skupiny z adresy a s prázdným `EVENT_ID`. ID diskuze od klienta se nepřijímá.

Pravidla textu, rodiče i zámku popsaná níže platí pro skupinu stejně, protože je obsahují společné metody. Skupinové operace se jmenují `createGroupComment` a `createGroupReply`.

## Přidání komentáře

`DiscussionFacade.createComment` ověří postupně přístup, text a vlákno a pak uloží komentář bez rodiče (`PARENT_ID` je `NULL`). Text kontroluje `CommentContent`; na rozdíl od názvu vlákna povoluje zalomení řádku a tabulátor. HTML se neodstraňuje ani neescapuje, ukládá se jako obyčejný text.

Tělo smí obsahovat jen `content`. `parentId` se odmítne jako každé neznámé pole, aby se zamýšlená odpověď tiše neuložila jako samostatný komentář. Odpovídání má vlastní operaci. Odpověď `201` nemá hlavičku `Location`, protože jeden komentář zatím nejde načíst zvlášť.

## Odpověď na komentář

`DiscussionFacade.createReply` ověří postupně přístup, text, vlákno a rodiče a pak uloží komentář s vyplněným `PARENT_ID`. Pravidla přístupu i textu jsou stejná jako u samostatného komentáře.

- **Rodiče určuje jen URL.** Bez něj se odpověď nedá poslat, takže z ní omylem nevznikne samostatný komentář. Tělo smí obsahovat jen `content`.
- **Rodič** musí být platný komentář téhož vlákna, jinak `404 Comment not found`. Může to být i odpověď; ukládá se vždy bezprostřední rodič, ne začátek větve, a hloubka není omezená. Vlákno si nová odpověď bere od rodiče (`DiscussionComment.createReply`). Kontroluje se jen přímý rodič, ne jeho předci.
- **Zámek.** Rodič se čte se sdíleným zámkem (`findValidForReply`, `PESSIMISTIC_READ`, v PostgreSQL `FOR SHARE`), aby ho nikdo nezneplatnil mezi kontrolou a uložením odpovědi. Složený cizí klíč to nezajistí, protože hlídá jen existenci a vlákno. Zámek je sdílený, takže souběžné odpovědi na stejný komentář na sebe nečekají. Budoucí mazání nebo úprava komentáře na dokončení odpovědi krátce počká.

## Nové komentáře v reálném čase

Nový komentář u akce se k jejím otevřeným diskuzím dostane přes Server-Sent Events (skupina to zatím nemá, US-07-09): prohlížeč drží otevřenou jednu HTTP odpověď a server do ní zapisuje. Stačí to, protože data tečou jen ze serveru; píše se dál běžným `POST`.

1. `DiscussionFacadeImpl` po uložení komentáře nebo odpovědi u akce zveřejní uvnitř transakce událost `CommentCreated`.
2. `DiscussionStreams.onCommentCreated` ji díky `@TransactionalEventListener(AFTER_COMMIT)` dostane až **po commitu**. Vrácený komentář se tak nikdy nerozešle a kdo na zprávu zareaguje dotazem, ten už komentář najde. Selhání doručení odpověď autorovi ani uložený komentář nezmění.
3. Pro každý otevřený stream téže akce se na samostatném vlákně znovu zavolá `requireReadAccess` a teprve pak se komentář odešle.
4. `SseDiscussionStream` ho převede na stejný `CommentResponse`, jaký vrací výpis.

Proti vzniku diskuze je to schválně naopak: diskuze musí vzniknout spolu s akcí, takže listener běží v transakci. Doručení nic neukládá, takže patří až za ni.

- **Otevřený stream není oprávnění.** Když kontrola neprojde z jakéhokoli důvodu, včetně výpadku databáze, nic se nepošle a stream skončí. Kdo číst smí, otevře nový a zbytek dočte přes REST. Prohlížeč to zvládne sám, jen dokud server neodpoví chybou; co má pak udělat frontend, popisuje REST dokumentace.
- **Přihlášení se ověřuje jen při otevření**, proto stream končí nejpozději po 10 minutách a `DiscussionStreamCleanup` v `sportmeet-app` ho ukončí hned při odhlášení a obnově hesla.
- **Otevření souběžné s odhlášením.** Požadavek ověřený před odhlášením se může zaregistrovat až po úklidu a ten by ho minul. Stream se proto nejdřív zaregistruje, pak se přes `DiscussionStreamAuthentication` znovu podívá do uložených dat, jestli session existuje a heslo se nezměnilo, a teprve potom něco pošle; jinak vrátí `401`.
- **`HEAD` se odmítá** (`405`). Spring by jinak otevřel stream bez těla, na kterém nejde poznat, že klient odešel.
- **Dva druhy vláken** (`DiscussionStreamConfiguration`). Kontrola práv potřebuje databázi, proto jen 4 vlákna a fronta 1000; při zaplnění se stream ukončí, místo aby čekal autor. Zápis do sítě může u klienta, který přestal číst, dlouho stát, proto má každý vlastní virtuální vlákno a nezdrží ostatní. Zápisy do jednoho streamu jdou po jednom a každý až na řadě zjistí, jestli stream ještě trvá, takže po odhlášení se čekající zahodí.
- **Stream nedrží databázové spojení.** Umožňuje to `spring.jpa.open-in-view=false` v `sportmeet-app`; se zapnutým by každá otevřená diskuze zabrala jedno spojení z poolu.
- **Vypnutí aplikace** ukončí streamy hned na začátku. Server totiž čeká na běžící požadavky až 30 sekund a otevřený stream je jeden z nich.
- **Do logu** jde jen ID, počet, čas a název třídy výjimky. Zpráva výjimky ze `SseEmitter.send` obsahuje odesílaná data, tedy text komentáře.

| Nastavení | Výchozí | Význam |
|---|---|---|
| `sportmeet.discussion.stream.timeout` | `PT10M` | nejdelší život streamu, musí být kladný |
| `sportmeet.discussion.stream.keep-alive` | `PT15S` | pauza mezi řádky, které drží spojení a odhalí odpojeného klienta |

**Známé meze:** seznam streamů je v paměti, takže funguje pro jednu instanci aplikace. Zmeškané zprávy se neopakují. Počet streamů na uživatele není omezený. Klientovi, který zmizí bez uzavření spojení (uspaný notebook, ztracená síť), může stream zůstat až do konce doby života. Otevřená diskuze prodlužuje přihlášení, protože se prohlížeč každých 10 minut připojí znovu.

## Vznik diskuze s akcí a se skupinou

Modul `event` po uložení nové akce zveřejní událost `EventCreated` a `application.EventDiscussionCreator` na ni založí prázdnou diskuzi. Stejně modul `group` po založení skupiny zveřejní `GroupCreated` a diskuzi založí `application.GroupDiscussionCreator`. Autorem diskuze je autor akce nebo zakladatel skupiny a čas vzniku je stejný.

- Listener je obyčejný synchronní `@EventListener`, takže běží ve **stejné transakci** jako vytvoření akce nebo skupiny (`Propagation.MANDATORY`; bez transakce skončí chybou). Když diskuzi nejde uložit, vrátí se zpět i akce nebo skupina.
- `@TransactionalEventListener` se nehodí: ve výchozím nastavení běží až po commitu, kdy už je akce nebo skupina uložená a selhání by ji nechalo bez diskuze.
- Akce a skupiny vytvořené dřív diskuzi nedostanou (žádná migrace je nedoplňuje, aplikace zatím není nikde nasazená). Čtení u takové akce vrací `discussionId: null`, založení vlákna `404 Discussion not found` a přidání komentáře nebo odpovědi `404 Thread not found`. U takové skupiny je to stejné: diskuze se vrátí s `discussionId: null`, založení vlákna skončí `404 Discussion not found` a čtení i přidání komentáře nebo odpovědi `404 Thread not found`. **Před prvním nasazením s daty je potřeba diskuze doplnit migrací.**
- Jiný způsob vzniku diskuze se přidávat nemá. Čtení nic nezakládá, ani u akce, ani u skupiny.

## Předběžná rozhodnutí

Body označené „předběžné“ jsou v Jiře otevřená rozhodnutí (**KAN-481**) a tým je má potvrdit. Do té doby podle DoD nelze KAN-455 (oprávnění ke čtení) označit za kompletně hotový. Totéž platí pro zakládání vláken (US-07-02), přidávání komentářů (US-07-03) a odpovědi (US-07-04): kromě těchto rozhodnutí jim chybí přístup přes účast `GOING`, která vznikne až s UC-06. U diskuze skupiny čeká na potvrzení, kdo ji smí číst (OD-07-01, KAN-582); psát smí podle BR-07-06 jen aktivní členové.

| Číslo | Téma | Současné chování | Stav |
|---|---|---|---|
| OD-07-01 | Kdo smí číst diskuzi skupiny | Jen aktivní členové skupiny, i když je `PUBLIC` | předběžné |
| OD-07-02 | Kdo smí číst a psát v diskuzi akce | Jen aktivní členové skupiny; `PUBLIC` přístup nedává | předběžné |
| OD-07-03 | Bývalý člen s účastí `GOING` | Nečte ani nepíše (účast v kódu zatím neexistuje) | předběžné |
| OD-07-04 | Zrušená a dokončená akce | Číst i psát jde; u neplatné akce ne | předběžné |
| OD-07-16 | Neplatný komentář | Skryje se i s odpověďmi, nepočítá se do `replyCount`; odpovědět na něj nejde, dřívější odpovědi v databázi zůstávají | předběžné |
| OD-07-05 | Vznik diskuze | Ve stejné transakci s vytvořením akce nebo skupiny; starší ji nemají, GET nic nezakládá | předběžné |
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

Seznam vláken používá běžné `page`/`size`, protože vláken je u akce i skupiny málo.

Dotazy se opírají o indexy `(DISCUSSION_ID, CREATED_AT, ID)`, `(THREAD_ID, CREATED_AT, ID)` a `(PARENT_ID, CREATED_AT, ID)`. Na PostgreSQL 17 se 100 000 komentáři a 2 000 vlákny trval každý z nich nejvýš zhruba 5 ms (měřeno 31. 12. 2026). Nejpomalejší byly dva krajní případy: 10 000 odpovědí novějších než poslední kořenový komentář, protože se při hledání kořenů přeskakují, a počítání 10 000 odpovědí na jeden komentář.

Víc platných diskuzí jedné akce nebo skupiny je poškozený stav dat: server žádnou nevybere, zapíše do logu chybu s ID akce nebo skupiny a vrátí obecné `500`. Na PostgreSQL tomu brání unikátní indexy.

## Hranice modulů

Modul závisí na `sportmeet-common`, `sportmeet-user`, `sportmeet-group` a `sportmeet-event`; žádný z nich nezávisí na něm. Cizí moduly používá jen přes balíčky `api`:

| Kontrakt | K čemu |
|---|---|
| `UserLookupFacade` (`user.api.lookup`) | ID aktivního uživatele podle loginu, jména autorů |
| `GroupMembershipLookupFacade` (`group.api.access`) | vztah uživatele ke skupině |
| `EventLookupFacade` (`event.api.access`) | platná akce dané skupiny a její název |
| `EventCreated` (`event.api.lifecycle`) | událost o nové akci, na kterou vzniká diskuze |
| `GroupCreated` (`group.api.lifecycle`) | událost o nové skupině, na kterou vzniká diskuze |

Naopak `api.access.DiscussionStreamAccess` modul nabízí ostatním: `closeStreams(login)` ukončí všechny otevřené streamy uživatele. `api.access.DiscussionStreamAuthentication` naopak implementuje `sportmeet-app` (`SessionStreamAuthentication`), protože session vlastní ona.

Moduly `event` a `group` o diskuzích nic nevědí, závislost vede jen směrem z `discussion`.

Ostatní moduly nesmí sahat do vnitřku `discussion`; pravidla hlídá `ArchitectureTest` v `sportmeet-app`.

Tabulky `T_DISCUSSION`, `T_DISCUSSION_THREAD` a `T_DISCUSSION_COMMENT` zakládá migrace `V11__create_discussion.sql`, částečné unikátní indexy `V11_1` (jen PostgreSQL), obě v `sportmeet-app`.

## Testování

- **Unit testy modulu:** pravidla přístupu, fasáda, vznik diskuze (`EventDiscussionCreatorTest`, `GroupDiscussionCreatorTest`), pravidla názvu (`ThreadTitleTest`) a textu komentáře (`CommentContentTest`), doručování (`DiscussionStreamsTest`), entity, kurzor, mapování odpovědí a chyb.
- **`sportmeet-app` na H2:** `EventThreadCreationHttpTest` (založení vlákna akce), `GroupThreadCreationHttpTest` (založení vlákna skupiny), `GroupDiscussionHttpTest` a `GroupDiscussionCommentsHttpTest` (čtení diskuze skupiny, oprávnění a oddělení od akcí a jiných skupin), `EventCommentCreationHttpTest` a `GroupCommentCreationHttpTest` (přidání komentáře u akce a ve skupině), `EventReplyCreationHttpTest` a `GroupReplyCreationHttpTest` (odpovědi), `EventDiscussionTransactionTest` a `GroupDiscussionTransactionTest` (akce nebo skupina se vrátí zpět, když diskuzi nejde uložit), `EventCommentTransactionTest` a `GroupCommentTransactionTest` (komentář i odpověď se vrátí zpět, když operace po uložení selže; u akce se doručuje až po commitu, u skupiny se zatím neoznamuje nic), `EventDiscussionStreamHttpTest` (co přijde, kdo smí poslouchat a co stream ukončí), `EventDiscussionStreamLifecycleTest` (doba života, spojení do databáze, zmizelý klient), `EventDiscussionStreamRevocationTest` (otevření souběžné s odhlášením a změnou hesla), `EventDiscussionStreamShutdownTest` (vypnutí na streamy nečeká), `EventCreationHttpTest` (nová akce má jednu diskuzi), `EventDiscussionHttpTest`, `EventDiscussionCommentsHttpTest`, `DiscussionPersistenceTest` a `DiscussionQueryCountTest` (počet SQL dotazů nezávisí na velikosti stránky). Testy čtení vkládají data diskuzí přímo do databáze, protože potřebují přesné časy, neplatné záznamy a odpovědi.
- **PostgreSQL:** `DiscussionPostgresTest` (Testcontainers, 27 testů včetně unikátních a cizích klíčů, indexů pro čtení, souběžných diskuzí, vláken, komentářů a odpovědí, jejich doručení, zámku na rodiči a rollbacku) potřebuje běžící **Docker**. Bez něj se přeskočí a sestavení projde, proto ve výpisu zkontroluj, jestli opravdu proběhl.

```bash
./mvnw -pl sportmeet-discussion -am test
./mvnw -pl sportmeet-app -am test
```

Na Windows použijte `mvnw.cmd`.

## Co chybí

- úpravy, mazání a moderace;
- detail jednoho vlákna (`GET` na adrese z `Location`);
- doplnění diskuze akcím a skupinám vytvořeným dřív;
- oznámení nových vláken, úprav a mazání přes stream;
- doručování mezi více instancemi aplikace;
- živé aktualizace diskuze skupiny (US-07-09): nové příspěvky ostatních se zatím objeví až po novém načtení;
- přístup přes účast `GOING` (UC-06).
