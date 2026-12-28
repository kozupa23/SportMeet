# sportmeet-discussion

## Účel modulu

`sportmeet-discussion` vlastní diskuze, jejich vlákna a komentáře. Aktuální implementace pokrývá **čtení diskuze u sportovní akce** (US-07-01): člen skupiny vidí vlákna, komentáře a odpovědi k danému termínu. Jde o organizační domluvu pod akcí, ne o plnohodnotný chat.

Skupiny, akce a uživatele modul nevlastní a ptá se na ně jen přes veřejné kontrakty jejich modulů. Autentizaci session zajišťuje `sportmeet-app`.

## Struktura a vrstvy

Základní package: `cz.osu.sportmeet.discussion`.

```text
src/
├── main/java/cz/osu/sportmeet/discussion/
│   ├── api/                        # REST controller, mapování DTO a HTTP chyb
│   │   └── dto/                    # EventDiscussionResponse, ThreadResponse, CommentResponse, …
│   ├── application/                # DiscussionFacade(Impl), EventDiscussionAccess, CommentCursor
│   │   ├── dto/                    # EventDiscussion, ThreadSummary, CommentView, CommentPage
│   │   └── exception/              # Aplikační výjimky
│   └── persistence/
│       ├── entity/                 # Discussion, DiscussionThread, DiscussionComment
│       ├── repository/             # Spring Data repository, ReplyCount
│       └── schema/                 # Názvy databázových objektů
└── test/java/.../discussion/       # Unit testy přístupu, fasády, kurzoru a mapování
```

| Vrstva | Odpovědnost |
|---|---|
| `api` | HTTP endpointy, převod odpovědi (časy v UTC) a mapování chyb na `ProblemDetail` |
| `application` | Kontrola stránkování a kurzoru, oprávnění ke čtení, čtecí transakce, skládání odpovědi |
| `persistence` | Entity (zatím jen pro čtení), repository a databázové názvy |

Balíček `domain` modul zatím nemá: čtení žádné vlastní stavy ani pravidla změn nepotřebuje.

Entity na sebe neodkazují přes JPA vazby, drží jen ID, takže nehrozí nechtěné načtení celého stromu komentářů.

## REST API

| Metoda | Endpoint | Účel |
|---|---|---|
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion` | Diskuze akce a stránka vláken (`page`, `size`) |
| `GET` | `/api/v1/groups/{groupId}/events/{eventId}/discussion/threads/{threadId}/comments` | Jedna úroveň komentářů vlákna (`parentId`, `cursor`, `size`) |

Oba vyžadují přihlášení (session cookie `SESSION`), CSRF token nepotřebují. `size` je 1–100, výchozí 20. Příklady odpovědí, chybové stavy a pokyny pro frontend jsou v [REST API dokumentaci](../docs/REST_API.md) (sekce 15), strojový kontrakt v [OpenAPI specifikaci](../docs/openapi.yaml).

## Kdo smí číst

Pravidlo je na **jednom místě**: `application.EventDiscussionAccess.requireReadAccess(login, groupId, eventId)`. Oba endpointy ho volají při každém požadavku ještě před načtením diskuze a nic se necachuje.

| Krok | Výsledek při neúspěchu |
|---|---|
| Aktivní účet | `403 User account not active` |
| Aktuální členství ve skupině (všechny role stejně) | nečlen veřejné skupiny `403 Operation not allowed`; nečlen soukromé, neexistující nebo neplatná skupina `404 Group not found` |
| Platná akce patřící této skupině (na stavu akce nezáleží) | `404 Event not found` |

Vlákno se pak hledá vždy spolu s ID diskuze této akce a rodičovský komentář spolu s ID vlákna, takže ID odjinud neotevřou cizí obsah. Skupinová diskuze se těmito endpointy nevrací.

## Předběžná rozhodnutí

Body označené „předběžné“ jsou v Jiře otevřená rozhodnutí (**KAN-481**) a tým je má potvrdit. Do té doby podle DoD nelze KAN-455 (oprávnění ke čtení) označit za kompletně hotový.

| Číslo | Téma | Současné chování | Stav |
|---|---|---|---|
| OD-07-02 | Kdo smí číst | Jen aktivní členové skupiny; `PUBLIC` čtení nedává | předběžné |
| OD-07-03 | Bývalý člen s účastí `GOING` | Nečte (účast v kódu zatím neexistuje) | předběžné |
| OD-07-04 | Zrušená a dokončená akce | Číst jde; neplatná akce ne | předběžné |
| OD-07-16 | Neplatný komentář | Skryje se i s odpověďmi, nepočítá se do `replyCount` | předběžné |
| OD-07-05 | Diskuze neexistuje | `200`, `discussionId: null`, GET nic nezakládá; vznik rozhodne US-07-02 | schváleno při návrhu |
| OD-07-07 | Hloubka odpovědí | Čtení ji neomezuje; limit patří do US-07-04 | schváleno při návrhu |
| OD-07-09 | Text komentáře | Vrací se beze změny jako prostý text; bezpečné vykreslení je na frontendu | návrh |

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

Ostatní moduly nesmí sahat do vnitřku `discussion`; pravidla hlídá `ArchitectureTest` v `sportmeet-app`.

Tabulky `T_DISCUSSION`, `T_DISCUSSION_THREAD` a `T_DISCUSSION_COMMENT` zakládá migrace `V11__create_discussion.sql`, částečné unikátní indexy `V11_1` (jen PostgreSQL), obě v `sportmeet-app`.

## Testování

- **Unit testy modulu:** pravidlo přístupu, fasáda, kurzor, mapování odpovědí a chyb.
- **`sportmeet-app` na H2:** `EventDiscussionHttpTest`, `EventDiscussionCommentsHttpTest`, `DiscussionPersistenceTest` a `DiscussionQueryCountTest` (počet SQL dotazů nezávisí na velikosti stránky). Data diskuzí se vkládají přímo do databáze, protože zápis přes API neexistuje.
- **PostgreSQL:** `DiscussionPostgresTest` (Testcontainers) potřebuje běžící **Docker**. Bez něj se přeskočí a sestavení projde, proto ve výpisu zkontroluj, jestli opravdu proběhl.

```bash
./mvnw -pl sportmeet-discussion -am test
./mvnw -pl sportmeet-app -am test
```

Na Windows použijte `mvnw.cmd`.

## Co chybí

- zápis: založení diskuze a vlákna, psaní komentářů, odpovídání, úpravy, mazání a moderace (US-07-02 a další);
- realtime doručování nových komentářů;
- skupinová diskuze (US-07-06); databáze na ni je připravená, API ne;
- přístup přes účast `GOING` (UC-06).
