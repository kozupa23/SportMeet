# Odesílání transakčních e-mailů

## Architektura

`EmailSender` a validovaný `EmailMessage` jsou v `sportmeet-common`. Doménové moduly (`sportmeet-user`, `sportmeet-group`) je mohou využívat bez závislosti na SMTP nebo Spring Mail. `SmtpEmailSender` v `sportmeet-app` je jediný transportní adaptér přes `JavaMailSender`.

Rozhraní odesílá pouze textové zprávy. Neposílá e-maily při registraci, neobsahuje rozhodování o resetu hesla nebo pozvánkách a nevystavuje veřejný HTTP endpoint. Pozvánky mohou být adresované i neregistrovaným příjemcům. Doménový modul musí nejprve ověřit oprávnění a pravidla konkrétního scénáře.

Příklad použití v aplikační službě: `emailSender.send(new EmailMessage(recipientEmail, subject, body));`. Při tvorbě resetovacích odkazů používat důvěryhodně nakonfigurovanou URL, nikoliv URL z HTTP `Host` hlavičky. Tyto odkazy zatím tato infrastruktura sama nevytváří.

## Chybové scénáře a omezení

`EmailSender.send` je synchronní a výjimky transportu propouští volajícímu. Úspěšný návrat znamená přijetí transportem, **nikoli garantované doručení do schránky**. Doménový use case musí navrhnout transakční pořadí a chování při selhání SMTP (např. odesílání po commitu, později outbox s retry). SMTP nevolat během dlouho držených DB transakcí. Automatické opakování e-mailů a rate limiting patří do samostatně navrženého procesu; tato infrastruktura je záměrně neimplementuje.

Unit testy kontrolují mapování hlaviček, vyřazení control-character injection a propagaci výpadku SMTP.