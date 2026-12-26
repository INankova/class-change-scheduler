import { readFileSync, readdirSync } from "node:fs";
import { join } from "node:path";
import { describe, expect, it } from "vitest";

const SOURCE = import.meta.dirname;
const ALLOWED = join(SOURCE, "access");

function everySourceFile(from: string): string[] {
  return readdirSync(from, { withFileTypes: true }).flatMap((entry) => {
    const path = join(from, entry.name);
    if (entry.isDirectory()) {
      return everySourceFile(path);
    }
    return /\.tsx?$/.test(entry.name) && !entry.name.endsWith(".d.ts") ? [path] : [];
  });
}

describe("identity lives in one layer", () => {
  const outside = everySourceFile(SOURCE).filter((path) => !path.startsWith(ALLOWED));

  it("has files to check", () => {
    expect(outside.length).toBeGreaterThan(5);
  });

  it.each(outside)("%s names no identity header", (path) => {
    expect(readFileSync(path, "utf8")).not.toMatch(/X-(Instructor|Student)-Id/);
  });

  it.each(outside.filter((path) => !path.includes("test")))("%s calls no fetch", (path) => {
    expect(readFileSync(path, "utf8")).not.toMatch(/\bfetch\s*\(/);
  });

  it.each(outside.filter((path) => !path.includes("test")))("%s opens no stream", (path) => {
    expect(readFileSync(path, "utf8")).not.toMatch(/new EventSource\s*\(/);
  });
});

describe("state is React and the URL, not a store", () => {
  const manifest = JSON.parse(
    readFileSync(join(SOURCE, "..", "package.json"), "utf8")) as {
      dependencies: Record<string, string>;
      devDependencies: Record<string, string>;
    };

  it.each(["redux", "@reduxjs/toolkit", "zustand", "mobx", "jotai", "recoil", "valtio"])(
    "does not depend on %s", (store) => {
      expect({ ...manifest.dependencies, ...manifest.devDependencies }).not.toHaveProperty(store);
    });
});
