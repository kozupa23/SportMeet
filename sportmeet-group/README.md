# sportmeet-group

Modul vlastní sportovní skupiny a členství v nich (role `OWNER`, `SECONDARY_OWNER`, `MEMBER`).
Veřejné endpointy jsou pod `/api/v1/groups` a `/api/v1/users/me/groups` a vyžadují přihlášení:

- `POST /api/v1/groups` – založení skupiny (navíc CSRF token),
- `GET /api/v1/groups/{id}` – detail skupiny; aktuální členové vidí i seznam členů, nečlen jen základní údaje
  veřejné skupiny. Soukromá, zneplatněná i neexistující skupina vrací stejné 404.
- `PATCH /api/v1/groups/{id}` – změna názvu, popisu a viditelnosti; smí jen `OWNER` (navíc CSRF token).
  Tělo musí obsahovat `version` z detailu; pokud se skupina mezitím změnila, vrací 409.
  Každá změna se zapíše do `T_GROUP_HISTORY` ve stejné transakci.
- `POST /api/v1/groups/{id}/members` – přímé přidání člena podle loginu; smí `OWNER` a `SECONDARY_OWNER`
  (navíc CSRF token). `201` vrací detail skupiny, `404 User not found`, `409 Already a member`.
  Přidání zvyšuje verzi skupiny a souběžná změna vrací `409 Group modified concurrently`.
  Vznik členství, včetně zakladatele při `POST /api/v1/groups`, se zapisuje do `T_GROUP_HISTORY`
  ve stejné transakci.
- `GET /api/v1/users/me/groups` – moje skupiny (aktivní členství v platných skupinách) s rolí, stránkovaně
  (`page`, `size` 1–100), seřazené podle názvu.

Identitu přihlášeného uživatele získává výhradně přes veřejný kontrakt modulu `user`
(`cz.osu.sportmeet.user.api.lookup.UserLookupFacade`); do interních balíčků modulu `user` nesahá.
