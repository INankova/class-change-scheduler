import { createContext, use, useCallback, useEffect, useMemo, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { ReactNode } from "react";
import { claimsIn } from "./claims";

const INSTRUCTOR_HEADER = "X-Instructor-Id";
const STUDENT_HEADER = "X-Student-Id";
const REMEMBERED = "class-change-scheduler.who";

export type Role = "instructor" | "student";

export type Credential =
  | { readonly kind: "token"; readonly token: string }
  | { readonly kind: "development" };

export type WhoIsAsking = {
  readonly role: Role;
  readonly id: string;
  readonly credential: Credential;
};

type Access = {
  readonly who: WhoIsAsking | null;
  readonly signIn: (who: WhoIsAsking) => void;
  readonly signOut: () => void;
};

const AccessContext = createContext<Access | null>(null);

export function sessionFrom(token: string): WhoIsAsking {
  const claims = claimsIn(token);
  const role = claims.role.toLowerCase();
  if (role !== "instructor" && role !== "student") {
    throw new Error(`this token is for a ${claims.role}, and this app serves neither`);
  }
  return { role, id: claims.sub, credential: { kind: "token", token } };
}

export function developmentSession(role: Role, id: string): WhoIsAsking {
  return { role, id, credential: { kind: "development" } };
}

export function headersOf(who: WhoIsAsking): Record<string, string> {
  if (who.credential.kind === "token") {
    return { Authorization: `Bearer ${who.credential.token}` };
  }
  return who.role === "instructor"
    ? { [INSTRUCTOR_HEADER]: who.id }
    : { [STUDENT_HEADER]: who.id };
}

export class ServerRefused extends Error {
  constructor(readonly status: number, readonly body: string) {
    super(`the server answered ${String(status)}`);
    this.name = "ServerRefused";
  }
}

const listeners = new Set<() => void>();

export function theSessionIsOver(): void {
  globalThis.sessionStorage.removeItem(REMEMBERED);
  for (const told of listeners) {
    told();
  }
}

async function answered(who: WhoIsAsking, path: string, init: RequestInit): Promise<Response> {
  const headers = new Headers(init.headers);
  for (const [name, value] of Object.entries(headersOf(who))) {
    headers.set(name, value);
  }
  const answer = await fetch(path, { ...init, headers });
  if (answer.status === 401) {
    theSessionIsOver();
  }
  if (!answer.ok) {
    throw new ServerRefused(answer.status, await answer.text());
  }
  return answer;
}

export async function streamOf(who: WhoIsAsking, path: string): Promise<EventSource> {
  const { ticket } = await request<{ ticket: string }>(who, `${path}-ticket`,
    { method: "POST" });
  return new EventSource(`${path}?ticket=${encodeURIComponent(ticket)}`);
}

export async function request<T>(who: WhoIsAsking, path: string,
                                 init: RequestInit = {}): Promise<T> {
  return (await (await answered(who, path, init)).json()) as T;
}

export async function fileFrom(who: WhoIsAsking, path: string): Promise<Blob> {
  return await (await answered(who, path, {})).blob();
}

export async function send(who: WhoIsAsking, path: string,
                           init: RequestInit = {}): Promise<void> {
  await answered(who, path, init);
}

function remembered(): WhoIsAsking | null {
  const kept = globalThis.sessionStorage.getItem(REMEMBERED);
  if (kept === null) {
    return null;
  }
  const who = JSON.parse(kept) as WhoIsAsking;
  return who.id === "" ? null : who;
}

export function AccessProvider({ children }: { readonly children: ReactNode }) {
  const [who, setWho] = useState<WhoIsAsking | null>(remembered);
  const cache = useQueryClient();

  const forget = useCallback(() => {
    setWho(null);
    cache.clear();
  }, [cache]);

  useEffect(() => {
    listeners.add(forget);
    return () => { listeners.delete(forget); };
  }, [forget]);

  const signIn = useCallback((asking: WhoIsAsking) => {
    globalThis.sessionStorage.setItem(REMEMBERED, JSON.stringify(asking));
    cache.clear();
    setWho(asking);
  }, [cache]);

  const signOut = useCallback(() => {
    theSessionIsOver();
  }, []);

  const access = useMemo(() => ({ who, signIn, signOut }), [who, signIn, signOut]);
  return <AccessContext value={access}>{children}</AccessContext>;
}

export function useAccess(): Access {
  const access = use(AccessContext);
  if (access === null) {
    throw new Error("useAccess outside an AccessProvider");
  }
  return access;
}

export function useWhoIsAsking(): WhoIsAsking {
  const { who } = useAccess();
  if (who === null) {
    throw new Error("useWhoIsAsking before anyone has signed in");
  }
  return who;
}
