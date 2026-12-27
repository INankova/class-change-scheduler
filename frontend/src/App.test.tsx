import { afterEach, describe, expect, it } from "vitest";
import { screen } from "@testing-library/react";
import App from "./App";
import { AN_INSTRUCTOR, A_STUDENT, show, signedInAs } from "./test/render";

describe("where each persona lands", () => {
  afterEach(() => { globalThis.sessionStorage.clear(); });

  it("sends anyone who has not said who they are to sign in", async () => {
    signedInAs(null);
    show(<App />, "/week");

    expect(await screen.findByRole("heading", { name: "Development sign-in" })).toBeVisible();
  });

  it("starts an instructor on the week", async () => {
    signedInAs(AN_INSTRUCTOR);
    show(<App />, "/");

    expect(await screen.findByRole("heading", { name: "Your week" })).toBeVisible();
  });

  it("starts a student on their classes", async () => {
    signedInAs(A_STUDENT);
    show(<App />, "/");

    expect(await screen.findByRole("heading", { name: "Your classes" })).toBeVisible();
  });

  it("does not let a student open an instructor screen", async () => {
    signedInAs(A_STUDENT);
    show(<App />, "/week");

    expect(await screen.findByRole("heading", { name: "Your classes" })).toBeVisible();
  });
});
