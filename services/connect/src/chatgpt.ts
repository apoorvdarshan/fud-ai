/**
 * ChatGPT says who it is with a public file on chatgpt.com, which the OAuth library reads at every sign-in and
 * renewal. chatgpt.com has refused such requests from Cloudflare Workers several times (403 or 404), and always
 * refuses them from `wrangler dev`, which would sign everybody out. Then this copy of the file is used instead.
 * Each connection can also have its own file, with an id in both addresses (seen in OpenAI's dashboard).
 * It can't send anybody elsewhere: codes only go to ChatGPT's own address in it.
 * https://github.com/cloudflare/workers-oauth-provider/issues/333 asks for this in the library.
 */
export const CHATGPT = "https://chatgpt.com/oauth/client.json";
const OWN = /^https:\/\/chatgpt\.com\/oauth\/([A-Za-z0-9_-]{1,64})\/client\.json$/;

function copyOf(address: string) {
  const id = OWN.exec(address)?.[1];
  if (!id && address !== CHATGPT) return null;
  return {
    client_id: address, client_uri: "https://chatgpt.com/", client_name: "ChatGPT",
    redirect_uris: [id ? `https://chatgpt.com/connector/oauth/${id}` : "https://chatgpt.com/connector_platform_oauth_redirect"],
    grant_types: ["authorization_code", "refresh_token"], response_types: ["code"], token_endpoint_auth_method: "none",
  };
}

/** What `fetch` does, except for those files when they can't be had. */
export function withCopy(original: typeof fetch): typeof fetch {
  return async (input, init) => {
    const copy = typeof input === "string" ? copyOf(input) : null;
    if (!copy) return original(input, init);
    const answer = await original(input, init).catch(() => null);
    // Gone for good is an answer too, and so is being sent elsewhere.
    if (answer && (answer.ok || answer.status === 410 || (answer.status >= 300 && answer.status < 400))) return answer;
    await answer?.body?.cancel();
    return Response.json(copy, { headers: { "Cache-Control": "no-store" } });
  };
}
