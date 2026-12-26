import { readFileSync, readdirSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { contrastBetween, theTailwindPalette } from "./palette";

const READABLE = 4.5;

const PAIRS: readonly { text: string; on: string; where: string }[] = [
  { text: "slate-900", on: "white", where: "body text and headings" },
  { text: "slate-800", on: "white", where: "the limiting factor, a week hour" },
  { text: "slate-700", on: "white", where: "times and secondary lines" },
  { text: "slate-600", on: "white", where: "explanations under a control" },
  { text: "slate-500", on: "white", where: "the hour scale and the place in the ranking" },
  { text: "slate-600", on: "slate-50", where: "a struck-through hour" },
  { text: "slate-500", on: "slate-50", where: "a class that has been cancelled" },
  { text: "slate-700", on: "slate-100", where: "the counts on the delivery panel" },
  { text: "slate-700", on: "slate-200", where: "the taken badge" },
  { text: "white", on: "slate-900", where: "the primary button" },
  { text: "white", on: "slate-700", where: "the instructor's own busy band" },
  { text: "white", on: "sky-700", where: "the New badge in the inbox" },
  { text: "sky-700", on: "white", where: "every link" },
  { text: "sky-800", on: "white", where: "the reminder button" },
  { text: "sky-900", on: "sky-50", where: "the headline when some have read it" },
  { text: "sky-900", on: "sky-100", where: "a change badge in the week" },
  { text: "slate-800", on: "sky-50", where: "a class in the instructor's week" },
  { text: "amber-900", on: "amber-50", where: "a clash, and the slot taken warning" },
  { text: "amber-900", on: "amber-100", where: "the compromise tag" },
  { text: "rose-700", on: "white", where: "every error line" },
  { text: "rose-900", on: "rose-100", where: "a cancelled class in the timetable" },
  { text: "rose-900", on: "rose-50", where: "the headline when an email failed" },
  { text: "emerald-700", on: "white", where: "the reminder on its way" },
  { text: "emerald-800", on: "white", where: "where a class moved to" },
  { text: "emerald-900", on: "emerald-50", where: "the headline when everyone has read it" },
  { text: "emerald-900", on: "emerald-100", where: "the badge when everyone has read it" },
];

const EXEMPT = new Set([
  "text-slate-400",
]);

function everyColourClassInTheScreens(): Set<string> {
  const used = new Set<string>();
  for (const folder of ["src/screens", "src/access"]) {
    for (const file of readdirSync(folder)) {
      if (file.endsWith(".test.tsx") || !file.endsWith(".tsx")) {
        continue;
      }
      const source = readFileSync(`${folder}/${file}`, "utf8");
      for (const [, found] of source.matchAll(
        /\b(?:enabled:|disabled:|hover:|aria-pressed:)?((?:text|bg)-(?:slate|sky|rose|amber|emerald|white|black)(?:-\d+)?)\b/g)) {
        if (found !== undefined) {
          used.add(found);
        }
      }
    }
  }
  return used;
}

describe("the contrast of what the screens actually use", () => {
  const palette = theTailwindPalette();

  it.each(PAIRS)("$text on $on is readable — $where", ({ text, on }) => {
    const front = palette.get(text);
    const behind = palette.get(on);
    expect(front, `${text} is not a colour this build has`).toBeDefined();
    expect(behind, `${on} is not a colour this build has`).toBeDefined();

    const ratio = contrastBetween(front as never, behind as never);
    expect(Number(ratio.toFixed(2)),
      `${text} on ${on} measures ${ratio.toFixed(2)}:1`).toBeGreaterThanOrEqual(READABLE);
  });

  it("knows every colour the screens paint with", () => {
    const measured = new Set(PAIRS.flatMap(({ text, on }) => [`text-${text}`, `bg-${on}`]));
    const unmeasured = [...everyColourClassInTheScreens()]
      .filter((colour) => !measured.has(colour) && !EXEMPT.has(colour))
      .sort();

    expect(unmeasured,
      "a colour the screens use is in no measured pair — add it to PAIRS or to EXEMPT")
      .toEqual([]);
  });
});
