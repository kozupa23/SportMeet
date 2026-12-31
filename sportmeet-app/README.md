# sportmeet-app

## Účel modulu

`sportmeet-app` je spustitelná Spring Boot aplikace a vstupní bod backendu SportMeet. Sestavuje ostatní backendové moduly do jednoho procesu, obsahuje konfiguraci autentizace, HTTP sessions a odchozího SMTP a spravuje databázové migrace.

Jde o **composition root** modulárního monolitu – business pravidla uživatelských účtů zůstávají ve `sportmeet-user`.

## Struktura

Základní package: `cz.osu.sportmeet`.

```text
src/
├── main/
│   ├── java/cz/osu/sportmeet/
│   │   ├── SportMeetApplication.java  # Spring Boot entry point
│   │   ├── api/                       # Autentizační REST endpointy a DTO
│   │   └── config/                    # Spring Security, UserDetailsService a mail/SmtpEmailSender
│   └── resources/
│       ├── application.properties     # Základní konfigurace včetně bezpečného SMTP
│       ├── application-local.properties # Lokální profil
│       └── db/migration/              # Flyway SQL migrace
└── test/
    ├── java/cz/osu/sportmeet/        # HTTP, persistence a integrační testy
    │   ├── architecture/             # ArchUnit testy hranic
    │   └── support/                  # Testovací pomocné třídy
    └── resources/
        └── application-test.properties
```

## Odpovědnosti

| Oblast                     | Aktuální řešení                                                                            |
|----------------------------|--------------------------------------------------------------------------------------------|
| Spuštění                   | `SportMeetApplication`                                                                     |
| Autentizace                | Spring Security `formLogin` a `SportMeetUserDetailsService`                                |
| Sessions                   | Spring Session JDBC; po resetu kontrola `credentialsVersion` a odstranění starých sessions |
| Konec živých diskuzí       | `DiscussionStreamCleanup` při odhlášení a po obnově hesla ukončí otevřené streamy uživatele; `SessionStreamAuthentication` odmítne stream, jehož přihlášení skončilo během otevírání |
| HTTP API                   | `AuthController`, `PasswordResetController` a Spring Security autentizační filtry          |
| Persistence infrastruktura | Datasource, Flyway migrace                                                                 |
| Odchozí e-maily            | `SmtpEmailSender` používající `JavaMailSender`; kontrakt v `sportmeet-common`              |
| Ověřování architektury     | ArchUnit testy                                                                             |

### Autentizační API

- `POST /api/v1/auth/password-reset-requests` – veřejné zahájení obnovy; doručení na aktuální e-mail účtu.
- `POST /api/v1/auth/password-reset` – jednorázové nastavení nového hesla.

- `GET /api/v1/auth/csrf` – získání CSRF tokenu.
- `GET /api/v1/auth/session` – informace o aktuální autentizované session.
- `POST /api/v1/auth/login` – přihlášení zpracovávané **Spring Security filtrem**, nikoliv metodou controlleru.
- Odhlášení zpracovává rovněž Spring Security podle konfigurace v `SecurityConfiguration`.

Při úpravách bezpečnosti zachovávat stávající session-based přístup a ověřovat chování CSRF a cookies.

## Databázová spojení a `open-in-view`

`spring.jpa.open-in-view=false` je v `application.properties` schválně. Výchozí `true` drží databázové spojení až do konce HTTP požadavku; stream diskuze trvá minuty, takže by pár otevřených diskuzí vyčerpalo celý pool a přestaly by odpovídat i ostatní endpointy. Důsledek: data pro odpověď se musí načíst uvnitř transakce ve fasádě, líné načítání až v controlleru skončí výjimkou `LazyInitializationException`.

## Odesílání e-mailů

`SmtpEmailSender` v `cz.osu.sportmeet.config.mail` je technický adaptér rozhraní `EmailSender` z modulu `sportmeet-common`. Používá Spring `JavaMailSender` pro odesílání textových transakčních e-mailů. Infrastruktura neobsahuje business logiku obnovy hesel ani pozvánek do skupin a neposkytuje veřejný endpoint pro libovolné rozesílání.

Mail službu budou moci využít například `sportmeet-user` (obnova hesla) a `sportmeet-group` (pozvánka pro registrovaného i neregistrovaného příjemce). Konkrétní modul odpovídá za oprávnění k odeslání, podobu obsahu, ochranu proti zneužití a správu případných tokenů.

### Produkční konfigurace

Bez profilu `local` vyžaduje `application.properties` SMTP autentizaci, STARTTLS a ověřování identity serveru. Připojení se nastavuje pomocí `SMTP_HOST`, `SMTP_PORT` (výchozí 587), `SMTP_USERNAME`, `SMTP_PASSWORD` a `MAIL_FROM`. Přístupové údaje nepatří do repozitáře. Konfigurace neumožňuje tichý přechod na nešifrovaný SMTP přenos.

Obecný adaptér `SmtpEmailSender` je **synchronní**, ale odesílání obnovovacích odkazů spouští `PasswordResetEmailListener`
**asynchronně po commitu** databázové transakce. Úspěšná HTTP odpověď neznamená doručení e-mailu; bez outboxu zatím neexistuje
garance opakovaného odeslání. Pro lokální smtp4dev aktivujte profil `local`.

Obnova používá `PASSWORD_RESET_URL` (produkčně povinná HTTPS adresa), `PASSWORD_RESET_TOKEN_TTL` (výchozí `PT30M`) a tokeny uložené
pouze jako hashe. Veřejné endpointy vyžadují CSRF a mají in-memory rate limiting.

Další podrobnosti a bezpečnostní omezení jsou v [`docs/EMAIL_SENDING.md`](../docs/EMAIL_SENDING.md).

## Databázové migrace

Migrace se nacházejí v `src/main/resources/db/migration`; migrace závislé na databázi jsou v `src/main/resources/db/vendor/{vendor}` (`postgresql`, `h2`):

| Migrace                                                           | Účel                                                                                      |
|-------------------------------------------------------------------|-------------------------------------------------------------------------------------------|
| `V1__initialize_database.sql`                                     | Inicializace databáze                                                                     |
| `V2__create_user.sql`                                             | Uživatelské účty                                                                          |
| `V3__create_spring_session.sql`                                   | Tabulky Spring Session JDBC                                                               |
| `V4__create_user_history.sql`                                     | Historie změn uživatele                                                                   |
| `V5__create_group.sql`                                            | Sportovní skupiny a členství                                                              |
| `V5_1__create_group_membership_rules.sql`                         | Pravidla členství přes částečné unikátní indexy (jen PostgreSQL; verze pro H2 je prázdná) |
| `V6__create_group_history.sql`                                    | Historie změn skupin                                                                      |
| `V8__create_password_reset.sql`                                   | Tokeny obnovy, revize přihlašovacích údajů a událost `PASSWORD_RESET`                     |
| `V9__add_membership_to_group_history.sql`                         | ID členství v historii skupin                                                             |
| `V10__create_event.sql`                                           | Sportovní akce                                                                            |
| `V11__create_discussion.sql`                                      | Diskuze, vlákna a komentáře                                                               |
| `V11_1__create_discussion_rules.sql`                              | Nejvýš jedna platná diskuze na akci a na skupinu (jen PostgreSQL; verze pro H2 je prázdná) |

Verze V7 není použitá: migrace ID členství v historii vznikla jako V7, ale do `main` se dostala až po V8, a proto byla
přečíslována na V9 (Flyway by starší neaplikovanou verzi v databázi, která už má V8, odmítl).

Aplikované Flyway migrace neupravovat. Při změně schématu přidat další verzovanou migraci.

## Závislosti a pravidla

- Modul závisí na `sportmeet-user` a přes něj využívá také `sportmeet-common`.
- Jako jediný backendový modul obsahuje hlavní Spring Boot entry point.
- Konfigurace Spring Security, Spring Session, recovery REST API a SMTP patří sem; doménovou správu uživatele řeší `sportmeet-user`.
- Implementace `EmailSender` je infrastrukturní adaptér; obsah a pravidla konkrétních e-mailů zůstávají v příslušných doménových modulech.
- Při integraci nových modulů zde přidávat pouze potřebné zapojení a infrastrukturu, nikoliv přenášet jejich business logiku do `sportmeet-app`.

## Spuštění a testování

Pro vývoj je nutné JDK 25 a PostgreSQL. Konfigurace připojení a obecné instrukce jsou v [hlavním README](../README.md).

Spuštění z kořene repozitáře po sestavení modulů:

```bash
./mvnw clean install
./mvnw -pl sportmeet-app spring-boot:run
```

Testy všech backendových modulů:

```bash
./mvnw clean verify
```

HTTP, persistence a architektonické testy modulu jsou v `src/test`. Testovací konfigurace používá H2.

Chování specifické pro PostgreSQL ověřuje `DiscussionPostgresTest`: spustí kontejner `postgres:17` přes Testcontainers a projde Flyway migrace včetně částečných unikátních indexů, omezení diskuzí a členství, indexy pro čtení, stránkování u akce i skupiny, souběžné zakládání diskuzí skupiny a vláken a přidávání komentářů a odpovědí u akce i skupiny, živé doručení u akce, odmítnutí prázdného komentáře databází, zámek na komentáři, na který se odpovídá, a to, že po neúspěšném zápisu nezůstane akce ani skupina bez diskuze, ani komentář. Potřebuje běžící Docker; bez něj se přeskočí (`disabledWithoutDocker`), takže sestavení ho nevyžaduje. Že testy opravdu proběhly, je potřeba zkontrolovat ve výpisu (počet přeskočených).

## Úplný REST API kontrakt

Autentizační endpointy uvedené výše jsou součástí společného kontraktu backendu. Podrobný popis všech aktuálních endpointů včetně request/response atributů, autentizace, CSRF a příkladů najdete v [`docs/REST_API.md`](../docs/REST_API.md); strojově čitelná OpenAPI specifikace je v [`docs/openapi.yaml`](../docs/openapi.yaml). Při změně přihlašovacího filtru, response DTO nebo bezpečnostních pravidel aktualizujte oba dokumenty a odpovídající integrační testy.
