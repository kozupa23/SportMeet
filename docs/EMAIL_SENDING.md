# Odesílání transakčních e-mailů

## Architektura

`EmailSender` a validovaný `EmailMessage` jsou v `sportmeet-common`. Doménové moduly (`sportmeet-user`, `sportmeet-group`) je mohou využívat bez závislosti na SMTP nebo Spring Mail. `SmtpEmailSender` v `sportmeet-app` je jediný transportní adaptér přes `JavaMailSender`.

Rozhraní odesílá pouze textové zprávy. Neposílá e-maily při registraci, neobsahuje rozhodování o resetu hesla nebo pozvánkách a nevystavuje veřejný HTTP endpoint. Pozvánky mohou být adresované i neregistrovaným příjemcům. Doménový modul musí nejprve ověřit oprávnění a pravidla konkrétního scénáře.

Příklad použití v aplikační službě: `emailSender.send(new EmailMessage(recipientEmail, subject, body));`. Při tvorbě resetovacích
odkazů používat důvěryhodně nakonfigurovanou URL, nikoliv URL z HTTP `Host` hlavičky. Odkazy pro obnovu hesla vytváří
`PasswordResetEmailListener` v `sportmeet-app` z nakonfigurované `PASSWORD_RESET_URL`; token získává z události
`PasswordResetIssued` publikované v transakci v `sportmeet-user`.

## Chybové scénáře a omezení

`EmailSender.send` je synchronní a výjimky transportu propouští volajícímu. Úspěšný návrat znamená přijetí transportem, **nikoli garantované doručení do schránky**. Doménový use case musí navrhnout transakční pořadí a chování při selhání SMTP (např. odesílání po commitu, později outbox s retry). SMTP nevolat během dlouho držených DB transakcí. Automatické opakování e-mailů a rate limiting patří do samostatně navrženého procesu; tato infrastruktura je záměrně neimplementuje.

Unit testy kontrolují mapování hlaviček, vyřazení control-character injection a propagaci výpadku SMTP.

## Obnova hesla – provozní informace

- `sportmeet.password-reset.url` / `PASSWORD_RESET_URL`: absolutní HTTPS URL stránky resetu hesla; v profilu `local` se používá
  `http://localhost:5173/reset-password`.
- `sportmeet.password-reset.token-ttl` / `PASSWORD_RESET_TOKEN_TTL`: doba platnosti tokenu, standardně 30 minut, maximálně jednu
  hodinu.
- Backend vystavuje veřejné endpointy `/api/v1/auth/password-reset-requests` a `/api/v1/auth/password-reset` se zapnutou CSRF
  kontrolou a in-memory limity podle IP a e-mailu.
- `PasswordResetEmailListener` zprávu předává SMTP adaptéru asynchronně až po commitu pomocí omezeného executor poolu. Výpadek SMTP
  nezpůsobí únik existence účtu, avšak zpráva se nyní automaticky neopakuje; spolehlivé doručení vyžaduje budoucí transactional
  outbox.
- Heslo ani raw token nejsou ukládány do historie a token se neukládá do databáze v otevřené podobě.
- Před nasazením resetovací stránky musí frontend odstranit token z URL bez zbytečného zpoždění a použít
  `Referrer-Policy: no-referrer`, bez analytiky a bez externích skriptů na stránce s tokenem.
- **Známé riziko:** Registrace neověřuje vlastnictví e-mailové adresy. Tým musí riziko tohoto rozhodnutí výslovně přijmout a
  zohlednit v bezpečnostním modelu.
