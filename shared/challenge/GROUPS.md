# Private challenge groups

A group is a private weekly leaderboard for people who have its invite code (#867). Points, weeks and the score upload are the ones in [`README.md`](README.md): a phone uploads its week once and every group reads it. The server only knows display names, weekly points and who is in which group. Food, weight, photos and health data stay on the phone.

## Limits

- Group name: 1 to 40 characters after trimming, no control characters, checked with the same rules as a display name where they fit.
- Up to 50 members in a group, up to 20 groups a person.
- Invite code: 10 characters from `ABCDEFGHJKMNPQRSTVWXYZ23456789`, shown as `ABCDE-FGHJK`. Input is upper-cased, and spaces and dashes are dropped.
- Invite link: `https://www.fud-ai.app/join-challenge#ABCDEFGHJK`. The code is in the fragment so it never reaches a server log. The app opens on the join screen with the code filled in; without the app the page shows the code and the store links. Its **Open Fud AI** button can't use the same address (a link to the site you're already on doesn't leave the browser), so it opens `fudai://join-challenge#ABCDEFGHJK`; the apps accept that like the invite link. Without a code after the `#` they open the empty join screen.
- One owner. The owner can rename or delete the group, remove members and replace the code (the old one stops working). If the owner leaves, or their profile is deleted, the member who joined first becomes the owner. A group without members is deleted.

## Being on the public leaderboard is a choice

A profile has `publicLeaderboard` (true for everyone who joined before groups existed). When it is false the person is left out of every public ranking, count, place and yesterday's place, in all periods, scorings and app versions. They can still open the public leaderboard, with `viewer: null` where the response allows it. Groups work the same either way.

`POST /profile` and `PATCH /profile` take an optional `publicLeaderboard` boolean (missing on POST means true, missing on PATCH means unchanged), and every profile response has it.

## API

All under `/api/challenge/v1`, with the same bearer token, error shape, rate limits and headers as the rest of the challenge API.

| Request | Body | Answer |
|---|---|---|
| `GET /groups` | | `{ groups: [Group] }`, oldest membership first |
| `POST /groups` | `{ name }` | 201 `{ group }` |
| `POST /groups/preview` | `{ code }` | `{ name, memberCount, alreadyMember }` |
| `POST /groups/join` | `{ code }` | `{ group }`; joining twice gives the same answer |
| `PATCH /groups/{groupId}` | `{ name }` | `{ group }`, owner only |
| `DELETE /groups/{groupId}` | | 204, owner only |
| `POST /groups/{groupId}/code` | | `{ group }` with a new code, owner only |
| `DELETE /groups/{groupId}/members/{participantId}` | | 204; yourself is leaving, anyone else needs the owner |
| `GET /groups/{groupId}/leaderboard?weekStart=YYYY-MM-DD` | | below |

`weekStart` has the same rules as in `/leaderboard`.

```json
Group = {
  "groupId": "uuid", "name": "Family", "code": "ABCDEFGHJK",
  "memberCount": 4, "isOwner": true, "joinedAt": "2026-12-30T18:00:00.000Z",
  "viewerRank": 2
}
```

`viewerRank` is the person's place in the current week, null with no points.

```json
{
  "group": Group, "weekStart": "2026-12-28", "updatedAt": "…",
  "members": [{
    "participantId": "uuid", "displayName": "Asha", "isViewer": true, "isOwner": false,
    "rank": 1, "totalPoints": 412,
    "points": { "activity": 100, "nutrition": 160, "consistency": 80, "hydration": 72 },
    "days": { "activity": 4, "nutrition": 4, "consistency": 4, "hydration": 5 }
  }]
}
```

Every member is listed. Places follow the same order as the public weekly leaderboard, counted inside the group. Members with 0 points come last, by name, with `rank: null`. The participant ids are the ones `/reports` takes, so a member can be reported.

Error codes: `group_not_found` 404 (also for a group you aren't in), `invalid_code` 404, `group_full` 409, `too_many_groups` 409, `not_group_owner` 403, `member_not_found` 404.

## In the apps

The challenge screen has a switch at the top: **Public** and **Groups**.

- Groups lists the person's groups (name, member count, their place this week), with **Create a group** and **Join with a code**.
- A group shows its weekly leaderboard with the points rows of the public one, all members, and **Invite** (share sheet with the link and the code). A menu has Rename, New invite code, Leave and Delete, and removing or reporting a member is on the member's row. Leaving, deleting, removing and replacing the code ask first.
- Someone without a challenge profile gets the usual sign-up with a switch **Show me on the public leaderboard**: off when they came from Groups, on when they came from Public. The same switch is in the profile editor.
- The last list and leaderboards are kept on the phone and shown at once, then refreshed when the screen opens or is pulled down. There is no background polling. Without a connection the saved copy stays, with a note.
