export function urlOf(to: RequestInfo | URL): string {
  if (typeof to === "string") {
    return to;
  }
  return to instanceof URL ? to.href : to.url;
}

export function bodyOf(init?: RequestInit): string {
  return typeof init?.body === "string" ? init.body : "";
}
