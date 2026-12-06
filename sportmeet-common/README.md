# sportmeet-common

## Účel modulu

`sportmeet-common` obsahuje malé společné typy a abstrahované technické prvky, které používají další backendové moduly. Neobsahuje samostatnou business funkcionalitu SportMeet ani spustitelnou aplikaci.

Do tohoto modulu patří pouze kód se skutečně sdíleným významem. Konkrétní doménová pravidla (např. uživatelé, členství nebo akce) mají zůstat ve svých modulech.

## Struktura

Základní package: `cz.osu.sportmeet.common`.

```text
src/
├── main/java/cz/osu/sportmeet/common/
│   ├── api/                 # Obecné typy pro REST odpovědi
│   ├── application/         # Sdílené aplikační výsledky a výjimky
│   └── persistence/         # Základní persistence typy a metadata
└── test/java/.../common/
    ├── application/         # Testy sdílených aplikačních typů
    └── persistence/         # Testy sdílených persistence typů
```

### Hlavní součásti

| Oblast | Typy | Účel |
|---|---|---|
| API | `PageResponse` | Společná reprezentace stránkované odpovědi |
| Application | `PageResult`, `InvalidInputException` | Aplikační stránkování a obecná chyba vstupu |
| Application | `TextInput` | Společné kontroly textu od uživatele: řídicí znaky a text bez viditelného znaku |
| Mail | `EmailSender`, `EmailMessage` | Sdílený kontrakt pro odesílání a validovaná textová e-mailová zpráva |
| Persistence | `DatabaseEntity`, `MainDatabaseEntity` | Základní kontrakty pro databázové entity |
| Persistence | `DataInfo`, `DataInfoObjectType`, `DataInfoSchema`, `DatabaseConstants` | Sdílená metadata a konstanty persistence |

## Sdílený e-mailový kontrakt

Package `cz.osu.sportmeet.common.mail` obsahuje rozhraní `EmailSender` a hodnotový typ `EmailMessage` s příjemcem, předmětem a textovým tělem zprávy. `EmailMessage` kontroluje vstupy a odmítá nebezpečné řídicí znaky v hlavičkách. Kontrakt nemá závislost na SMTP, Spring Mail, konkrétním poskytovateli ani uživatelském účtu – e-mail lze poslat také dosud neregistrované osobě.

SMTP implementace `SmtpEmailSender` patří do `sportmeet-app`. Za pravidla odeslání, oprávnění, obsah a zabezpečení resetovacích či pozvánkových tokenů odpovídají volající doménové moduly. Samotná infrastruktura zatím neposkytuje retry, frontu ani rate limiting.

Podrobnosti konfigurace a lokálního vývoje jsou v [`docs/EMAIL_SENDING.md`](../docs/EMAIL_SENDING.md).

## Závislosti a pravidla

- Modul je běžná Maven knihovna, nikoliv Spring Boot aplikace.
- `sportmeet-user` závisí na `sportmeet-common`.
- `sportmeet-common` nesmí záviset na konkrétních doménových modulech, například `sportmeet-user`.
- Nepřidávat sem typy jen proto, že se používají ve dvou třídách. Nejprve ověřit, že jde o stabilní sdílený kontrakt.
- Modul nevlastní žádné samostatné REST endpointy ani databázové migrace.
- `EmailSender` je pouze sdílený kontrakt; konkrétní SMTP adaptér je v `sportmeet-app`.

## Testování

V modulu jsou mimo jiné testy `DataInfoTest`, `TextInputTest` a `EmailMessageTest`. Testy spouštějte z kořenové složky projektu pomocí Maven Wrapperu:

```bash
./mvnw -pl sportmeet-common test
```

Na Windows použijte `mvnw.cmd` místo `./mvnw`.

Podrobnosti k sestavení celého projektu jsou v [hlavním README](../README.md).
