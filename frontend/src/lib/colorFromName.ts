//taken from: https://dev.to/marcoslooten/creating-avatars-with-colors-using-the-modulus-41g7

// Every colour keeps white initials above 4.5:1 contrast.
const colors: string[] = [
  "#0f766e",
  "#1d4ed8",
  "#7e22ce",
  "#be123c",
  "#b45309",
  "#4d7c0f",
  "#475569",
];

function numberFromText(text: string): number {
  const charCodes = Array.from(text)
    .map((char) => char.charCodeAt(0))
    .join("");
  return parseInt(charCodes.slice(0, 15), 10); // limit to avoid overflow
}

export default function colorFromName(fullName: string): string {
  const index = numberFromText(fullName) % colors.length;
  return colors[index];
}
