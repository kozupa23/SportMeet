# SportMeet

Backend aplikace SportMeet postavená na Spring Bootu.

## Požadavky

- JDK 25
- Git
- IntelliJ IDEA
- PostgreSQL

Samostatnou instalaci Mavenu nepotřebuješ. Projekt obsahuje Maven Wrapper, který používá Maven 3.9.16.

## Stažení projektu

Tyhle kroky uděláš jen jednou. Potřebuješ nainstalovaný [Git](https://git-scm.com/downloads).

1. Otevři terminál: na Windows Git Bash nebo PowerShell, na Linuxu/macOS Terminál. Příkazem `cd` přejdi do složky, kam chceš projekt uložit.
2. Pokud jsi Git na tomhle počítači ještě nepoužíval, nastav své jméno a e-mail. Git je zapisuje ke každému commitu a bez nich commit neudělá. Použij stejný e-mail jako na GitHubu, aby se commity propojily s tvým účtem:

   ```bash
   git config --global user.name "Jan Novák"
   git config --global user.email "jan.novak@example.com"
   ```

   Stačí to jednou, platí to pro všechny projekty na tomhle počítači.

3. Stáhni repozitář. Ve složce z prvního kroku se vytvoří složka `SportMeet`:

   ```bash
   git clone https://github.com/kozupa23/SportMeet.git
   ```

4. Přejdi do složky projektu:

   ```bash
   cd SportMeet
   ```

5. Zapni kontrolu zpráv commitů (víc v sekci [Commit zprávy](#commit-zprávy)):

   ```bash
   git config core.hooksPath .githooks
   ```

   Příkaz nic nevypíše. Jestli je kontrola zapnutá, ověříš příkazem `git config core.hooksPath`, který vypíše `.githooks`.

## První spuštění v IntelliJ IDEA

1. Stáhni projekt podle sekce [Stažení projektu](#stažení-projektu).
2. V IntelliJ IDEA zvol **Open** a otevři kořenovou složku projektu (tu, ve které je `pom.xml`).
3. Pokud IDEA nenajde JDK 25, nastav nebo stáhni ho přes **File -> Project Structure -> Project SDK**.
4. V **Settings -> Build, Execution, Deployment -> Build Tools -> Maven** nastav Maven home path na **Use Maven wrapper**.
5. Nech IntelliJ dokončit Maven import a stažení dependencies.
6. Spusť sdílenou konfiguraci **SportMeet**, případně přímo `SportMeetApplication`.

Pro spuštění aplikace je potřeba PostgreSQL. Výchozí připojení používá databázi
`sportmeet` na `localhost:5432` a uživatele `sportmeet`. Heslo nastav v
proměnné prostředí `DB_PASSWORD`; adresu a uživatele lze změnit pomocí
`DB_URL` a `DB_USERNAME`. Ukázka vytvoření databáze je v `database/init.sql`;
před jejím použitím změň ukázkové heslo. Pro automatické testy se používá H2.

## Spuštění bez IntelliJ IDEA

Windows:

```powershell
.\mvnw.cmd clean install
.\mvnw.cmd -pl sportmeet-app spring-boot:run
```

Linux/macOS:

```bash
./mvnw clean install
./mvnw -pl sportmeet-app spring-boot:run
```

První příkaz sestaví a nainstaluje moduly do lokálního Maven repozitáře.

## Testy

Windows:

```powershell
.\mvnw.cmd test
```

Linux/macOS:

```bash
./mvnw test
```

Testy na skutečném PostgreSQL (Testcontainers) potřebují běžící Docker; bez něj se přeskočí a sestavení projde.

Coverage s JaCoCo:

Windows:

```powershell
.\mvnw.cmd clean verify
```

Linux/macOS:

```bash
./mvnw clean verify
```

HTML reporty se vytvoří v `target/site/jacoco/index.html` každého modulu.

## Maven

Projekt používá Maven Wrapper (`mvnw`, `mvnw.cmd`). Verze Mavenu je definovaná v:

```text
.mvn/wrapper/maven-wrapper.properties
```

Díky tomu všichni vývojáři i CI používají stejnou verzi Mavenu a není nutné udržovat vlastní Maven instalaci.

## Commit zprávy

Zprávy commitů používají formát [Conventional Commits](https://www.conventionalcommits.org/):

```text
typ(scope): popis
```

Scope je volitelný. Vykřičník před dvojtečkou (`feat!: ...`) značí breaking change.

| Typ | Použití |
|-----|---------|
| `feat` | nová funkcionalita |
| `fix` | oprava chyby |
| `docs` | dokumentace |
| `style` | formátování kódu bez změny chování |
| `refactor` | úprava kódu bez změny chování |
| `perf` | zlepšení výkonu |
| `test` | testy |
| `build` | build, Maven, závislosti |
| `ci` | konfigurace CI |
| `chore` | ostatní údržba |
| `revert` | vrácení dřívější změny |

Příklady:

```text
feat: registrace uživatele
fix(auth): oprava expirace tokenu
```

Formát kontroluje hook `.githooks/commit-msg`. Zprávy, které generuje Git (`Merge ...`, `Revert "..."`, `fixup!`, `squash!`), projdou bez kontroly.

Hook se zapíná při [stažení projektu](#stažení-projektu). Pokud máš projekt naklonovaný dřív, spusť v jeho kořenové složce:

```bash
git config core.hooksPath .githooks
```

## Co patří do Gitu

Do repozitáře patří zdrojové kódy, `pom.xml`, Maven Wrapper, `.githooks/`, `.run/`, `.editorconfig`, `.gitattributes`, `.gitignore` a README.

Naopak se necommitují `.idea/`, `*.iml`, `target/`, lokální `.env` soubory ani soubory se secrets.


## Code review

Větev `main` je chráněná a změny do ní se provádějí pouze přes Pull Request.

Každý Pull Request musí před sloučením schválit alespoň jeden z definovaných Code Owners. Autor Pull Requestu nemůže schválit vlastní změny.

Code Owners jsou definováni v souboru:

```text
.github/CODEOWNERS
```

Aktuálně jsou pro celý repozitář nastaveni (prozatím):

```text
* @kozupa23 @kozuev80
```

To znamená:

- Pull Request vytvořený `@kozupa23` musí schválit `@kozuev80`.
- Pull Request vytvořený `@kozuev80` musí schválit `@kozupa23`.
- Pull Request ostatních členů týmu může schválit kterýkoliv z těchto dvou Code Owners.
- Přímý push do `main` není povolen.
- Force push do `main` není povolen.
- Všechny otevřené review konverzace musí být před mergem vyřešené.
- Pokud jsou po schválení přidány nové commity, je vyžadováno nové schválení.

Doporučený postup:

```text
vlastní větev -> commit -> push -> Pull Request -> code review -> merge do main
```


## Multi-module Maven

Backend tvoří Maven moduly `sportmeet-app` (spustitelná Spring Boot aplikace),
`sportmeet-user` (uživatelé a jejich historie), `sportmeet-group` (sportovní skupiny a členství),
`sportmeet-event` (sportovní akce, vytváření, detail a účast), `sportmeet-discussion` (diskuze u akcí: čtení, zakládání vláken,
přidávání komentářů a odpovědí)
a `sportmeet-common` (sdílené typy).

Pro IntelliJ: po otevreni projektu znovu nacist Maven projekty a v pripade potreby opravit Spring Boot run konfiguraci tak, aby odkazovala na `sportmeet-app`.

## REST API a dokumentace

Přehled implementovaných endpointů, příklady požadavků a odpovědí jsou v
[`docs/REST_API.md`](docs/REST_API.md). Strojově čitelný kontrakt je v
[`docs/openapi.yaml`](docs/openapi.yaml).

Vytvoření jednorázové sportovní akce v existující skupině zajišťuje modul `sportmeet-event`:

```http
POST /api/v1/groups/{groupId}/events
```

Operace vyžaduje přihlášení, platný CSRF token a aktivní členství s rolí `OWNER`
nebo `SECONDARY_OWNER`. Při vytvoření se organizátor automaticky nepřihlašuje.
Podrobnosti včetně validace časů a chybových odpovědí jsou v dokumentaci REST API.

Detail konkrétní akce je dostupný na `GET /api/v1/groups/{groupId}/events/{eventId}`
pro aktivní členy platné skupiny bez ohledu na její viditelnost. Vrací uložený stav,
autora, termín, uzávěrku, kapacitu a verzi; neprovádí doménové zápisy.

Účast na akci (UC-06) má samostatné endpointy `GET …/attendance` a `PUT …/attendance/me`. Aktivní členové skupiny mohou zobrazit
potvrzené účastníky a před uzávěrkou změnit vlastní odpověď. Detail akce se nemění. Při odebrání člena se jeho odpovědi na budoucí
plánované akce zneplatní a obsazená místa se uvolní.


### Stránkované přehledy akcí

- `GET /api/v1/groups/{groupId}/events` – akce konkrétní skupiny.
- `GET /api/v1/users/me/events` – všechny dostupné akce skupin, ve kterých má přihlášený uživatel aktivní platné členství.

Oba endpointy vyžadují aktivní účet, platnou skupinu a aktivní platné členství (všechny role). Neplatné akce se nezobrazují. Stav akce se pouze čte. Bez CSRF, bez request body, `Cache-Control: no-store`.

Parametry: `page` (od 0, výchozí 0), `size` (1–100, výchozí 20), `status` (`PLANNED`, `CANCELLED`, `COMPLETED`), `from` (včetně), `to` (bez horní hranice samotné), oba časové filtry podle `startsAt` ve formátu ISO 8601 s offsetem, `attendance` (`GOING`, `NOT_GOING`, `UNANSWERED`). Filtry se kombinují pomocí AND. Výchozí řazení `startsAt ASC, id ASC`. Bez filtrů jsou zahrnuty všechny stavy a termíny.

`200` vrací standardní stránku `content`, `page`, `size`, `totalElements`, `totalPages`, i pro prázdný výsledek. Položka obsahuje `id`, `groupId`, `groupName`, `title`, `place`, `startsAt`, `endsAt`, `registrationDeadline`, `status`, `capacityLimit`, `totalGoing`, `myResponse`. `capacityLimit: null` znamená neomezenou kapacitu, `myResponse: null` znamená bez platné odpovědi. Počet zahrnuje pouze platné odpovědi GOING. Úplný detail a seznam účastníků mají vlastní endpointy.

Chyby: `400` neplatné parametry, `401` bez autentizace, `403` neaktivní účet nebo nečlen veřejné skupiny, `404` chybějící, neplatná nebo skrytá skupina (u skupinového endpointu).
