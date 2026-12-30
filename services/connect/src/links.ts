import { randomText } from "./crypto";

const LINK = /^lnk_[A-Za-z0-9_-]{22}$/;
const TOKEN = /^[A-Za-z0-9_-]{43}$/;

/** 128 random bits. */
export function newLink(): string { return `lnk_${randomText(16)}`; }
/** 256 random bits. */
export function newToken(): string { return randomText(32); }
export function isLink(text: string): boolean { return LINK.test(text); }
export function isToken(text: string): boolean { return TOKEN.test(text); }

export function linkOf(env: Env, link: string) { return env.LINKS.getByName(link); }
