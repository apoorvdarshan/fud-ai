# Sign In with OpenRouter and Hugging Face

People can sign in to their own OpenRouter or Hugging Face account instead of pasting an API
key. Pasting a key still works, and one takes the place of the other. Neither provider has to
approve the app, and there is no client secret.

| | OpenRouter | Hugging Face |
| --- | --- | --- |
| What we get | A normal API key on the person's account, named "Fud AI" | An access token that expires, and a refresh token |
| What pays | Their credits; some models are free | Their paid credits (Pro includes a small amount) |
| Client ID | None | The address of [`web/.well-known/oauth-cimd`](../web/.well-known/oauth-cimd), a file that describes the app |
| Permission | A key; the person can set a spending limit on OpenRouter's page | `inference-api` only |
| Provider docs | [PKCE](https://openrouter.ai/docs/guides/overview/auth/oauth) | [OAuth](https://huggingface.co/docs/hub/oauth), [endpoints](https://huggingface.co/.well-known/openid-configuration) |

## The steps

1. The app makes a random `state` and PKCE verifier and opens the provider's page in the
   system's browser: `ASWebAuthenticationSession` on iPhone, a Custom Tab on Android. Only the
   verifier's SHA-256 challenge goes along.
2. The provider sends the person to `https://www.fud-ai.app/ai-sign-in/openrouter` or
   `/ai-sign-in/huggingface`. [`ai-sign-in-return.ts`](../web/ai-sign-in-return.ts) shows the same static page for both,
   and its script opens `fudai://ai-sign-in/<provider>` with the `code`, `state` or `error` it was
   given. The button does the same, for Android browsers that wait for a tap.
3. The app checks `state` and swaps the code, together with the verifier, directly with the
   provider. The code is useless without the verifier, which never leaves the phone.

An attempt lasts 10 minutes and works once. Android may end the app while the browser is open, so
it keeps the attempt in the encrypted key file. On iPhone the browser window belongs to the app,
so memory is enough. OpenRouter sends no `state` back when the person says no; an answer with
neither a `state` nor a `code` therefore counts as a no.

Hugging Face's `redirect_uris` must match exactly, so change the file, the page and both apps
together. The website has to be live before an app version with these buttons is.

## What is saved

All of it is in the Keychain or Android's encrypted key file (`KeyStore.kt`), never in settings,
backups, exports or logs.

| Entry | Holds |
| --- | --- |
| The provider's usual key entry | OpenRouter's key, exactly like a pasted one |
| `ai_sign_in_openrouter` | A hash of that key, so the app knows it came from a sign-in |
| `ai_sign_in_huggingface` | Access token, refresh token, expiry and whether Hugging Face ended the sign-in, as one entry |
| `ai_sign_in_pending` | Android only: the attempt in progress |

## Renewing Hugging Face's token

`AISignIn.requestKey` (Swift) and `AiSignIn.requestKey` (Kotlin) give every request its key. A
token with less than 5 minutes left is renewed first. Requests that arrive meanwhile wait for the
same renewal, and the new tokens are saved before any of them is used, because Hugging Face may
replace the refresh token each time.

| Hugging Face's answer | What happens |
| --- | --- |
| `invalid_grant` | The sign-in is over. Requests fail with "Sign in to Hugging Face again", like any other provider error, so backups take over. |
| No connection, or a server error | The sign-in stays. The old token is used while it still works. |

## Signing out

- **Hugging Face:** the tokens are deleted on the phone, then revoked at Hugging Face in the
  background.
- **OpenRouter:** the key is deleted on the phone. Only its owner can delete it at OpenRouter, so
  the app offers `https://openrouter.ai/keys/<SHA-256 of the key>`, the key's own page.
- Delete All Data does the same on the phone and revokes Hugging Face's tokens.

## Tests

`AISignInTests` and `AiSignInTest` go through all of this with fake providers.
`web/tests/ai-sign-in.test.mjs`, `ai-sign-in-worker.test.ts` and `csp.test.mjs` cover the page,
its headers and the client file.
