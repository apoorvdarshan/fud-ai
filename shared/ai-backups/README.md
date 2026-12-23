# AI backups

Which AI model answers a request when someone uses their own keys, and what happens when one
fails. Text uses the photo setup, or one of its own. Both apps' tests read `examples.json`.

1. The primary is tried first, then the backups from top to bottom. The first good answer wins.
2. `plans`: a backup is passed over, without counting as a failure, when it is the same as the
   primary or an earlier backup (provider, model and server), its provider is unknown to this
   version, its key is missing, it can't run on this phone, it has no server, or it takes fewer
   photos than the request has. A primary that takes too few photos is passed over too. `tries`
   lists what is left: 0 is the primary, 1 the first backup.
3. `photoLimits`: the camera and picker allow the smaller of the primary's limit and the largest
   limit among the usable backups. `null` is a model without its own limit, which takes 10.
4. `retries`: while another usable model is left, a 429 moves on at once and a 503 or 529 gets one
   retry after a second. The last one keeps the waits it always had (`waits`). `null` is no retry.
5. `runs`: every answer gets the same check, so an unusable one (`bad`) moves on like a failure.
   A cancel stops everything, and so does a photo that can't be read. For daily goals the app's own
   formula takes over only after `failed`.
6. `reasons`: the reason shown when everything failed. A primary that runs on the phone gives its
   own. Otherwise it is the last one, but with several backups a vague reason (a general failure or
   an unreadable answer) gives way to the last clear one. The numbers count from 0.
7. `moves`: the single backup of older versions becomes the first entry. One that was turned off
   doesn't come back. It stays the source until a list is saved, also after restoring an old backup.
   `sharedServer` is the address the primary and the backup shared in the oldest versions.
8. `saved`: a provider this version doesn't know is kept in the list, unused, and other broken rows
   are dropped.
9. `cleaned`: models that were replaced are updated in every entry, and an entry that then repeats an
   earlier one goes.
10. `orders`: a new order of the shown entries leaves unknown ones where they were.
11. `texts`: whether a request without photos uses the photo setup: its primary and its backups in the
    same order. It has its own when one was chosen (`ownMain`), or when an older version had a backup
    for text only (`ownBackup`) that wasn't moved to a list yet (`savedList`), so nobody's answers
    change. Going back to the photo setup keeps the own one for later. A photo limit never matters
    without photos.
12. `limits`: what is offered when every model failed and the reason is a limit: another backup, and
    Fud AI's own AI. `plans` opens the plans, `access` the switch for someone who has a plan. Only
    food logging and Coach show it.
