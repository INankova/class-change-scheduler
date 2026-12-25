import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, render, screen } from "@testing-library/react";
import UndoToast from "./UndoToast";

const DEADLINE = "2026-03-01T10:00:10Z";

function at(moment: string) {
  vi.setSystemTime(new Date(moment));
}

function toast(props: Partial<Parameters<typeof UndoToast>[0]> = {}) {
  return render(
    <UndoToast
      deadline={DEADLINE}
      undone={false}
      onUndo={() => undefined}
      onExpire={() => undefined}
      {...props}
    />,
  );
}

function tick(seconds: number) {
  act(() => {
    vi.advanceTimersByTime(seconds * 1000);
  });
}

describe("the undo toast", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    at("2026-03-01T10:00:00Z");
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it("says how long is left before the students are told", () => {
    toast();

    expect(screen.getByRole("status")).toHaveTextContent("Telling the students in 10 s");
  });

  it("counts down as the seconds go by", () => {
    toast();

    tick(4);

    expect(screen.getByRole("status")).toHaveTextContent("Telling the students in 6 s");
  });

  it("offers a way out while the window is open", () => {
    const onUndo = vi.fn();
    toast({ onUndo });

    screen.getByRole("button", { name: "Undo" }).click();

    expect(onUndo).toHaveBeenCalledOnce();
  });

  it("takes the way out away once the window has closed", () => {
    toast();

    tick(11);

    expect(screen.queryByRole("button", { name: "Undo" })).toBeNull();
    expect(screen.getByRole("status")).toHaveTextContent("Sent. The students have been told.");
  });

  it("tells the screen when the window closed, so the bar can come back", () => {
    const onExpire = vi.fn();
    toast({ onExpire });

    tick(11);

    expect(onExpire).toHaveBeenCalled();
  });

  it("says plainly that nobody was told once undone", () => {
    toast({ undone: true });

    expect(screen.getByRole("status"))
      .toHaveTextContent("Undone. Nobody was told, and the room is free again.");
  });

  it("stops counting once undone, so the text cannot change under the instructor", () => {
    toast({ undone: true });

    tick(30);

    expect(screen.getByRole("status")).toHaveTextContent("Undone.");
  });

  it("reads the deadline the server sent rather than assuming ten seconds", () => {
    toast({ deadline: "2026-03-01T10:00:03Z" });

    expect(screen.getByRole("status")).toHaveTextContent("Telling the students in 3 s");
  });

  it("announces itself without stealing focus", () => {
    toast();

    expect(screen.getByRole("status")).toBeInTheDocument();
    expect(document.activeElement).toBe(document.body);
  });
});
