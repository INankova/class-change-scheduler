import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const THEME = fileURLToPath(
  import.meta.resolve("tailwindcss/theme.css"));

const OKLCH = /--color-([a-z]+-\d+|white|black):\s*(?:oklch\(([\d.]+)%\s+([\d.]+)\s+([\d.]+)\)|#([0-9a-f]{3,6}))/gi;

export type Srgb = readonly [number, number, number];

function fromOklch(lightness: number, chroma: number, hueDegrees: number): Srgb {
  const hue = (hueDegrees * Math.PI) / 180;
  const a = chroma * Math.cos(hue);
  const b = chroma * Math.sin(hue);

  const l = (lightness + 0.3963377774 * a + 0.2158037573 * b) ** 3;
  const m = (lightness - 0.1055613458 * a - 0.0638541728 * b) ** 3;
  const s = (lightness - 0.0894841775 * a - 1.2914855480 * b) ** 3;

  return [
    4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
    -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
    -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s,
  ];
}

function fromHex(hex: string): Srgb {
  const full = hex.length === 3 ? hex.replace(/./g, (digit) => digit + digit) : hex;
  return [0, 2, 4].map((at) => {
    const channel = Number.parseInt(full.slice(at, at + 2), 16) / 255;
    return channel <= 0.04045 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
  }) as unknown as Srgb;
}

export function theTailwindPalette(): ReadonlyMap<string, Srgb> {
  const css = readFileSync(THEME, "utf8");
  const colours = new Map<string, Srgb>([
    ["white", [1, 1, 1]],
    ["black", [0, 0, 0]],
  ]);
  for (const [, name, lightness, chroma, hue, hex] of css.matchAll(OKLCH)) {
    if (name === undefined) {
      continue;
    }
    colours.set(name, hex === undefined
      ? fromOklch(Number(lightness) / 100, Number(chroma), Number(hue))
      : fromHex(hex));
  }
  return colours;
}

export function luminanceOf([red, green, blue]: Srgb): number {
  const clamp = (channel: number) => Math.min(1, Math.max(0, channel));
  return 0.2126 * clamp(red) + 0.7152 * clamp(green) + 0.0722 * clamp(blue);
}

export function contrastBetween(one: Srgb, other: Srgb): number {
  const brighter = Math.max(luminanceOf(one), luminanceOf(other));
  const darker = Math.min(luminanceOf(one), luminanceOf(other));
  return (brighter + 0.05) / (darker + 0.05);
}
