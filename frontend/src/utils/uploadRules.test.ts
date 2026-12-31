import { describe, expect, it } from "vitest";
import {
  checkArtworkFile,
  checkAudioFile,
  detectAudioType,
  MAX_ARTWORK_BYTES,
  MAX_AUDIO_BYTES,
  MAX_TITLE_LENGTH,
  titleFromFileName,
} from "./uploadRules";

const file = (name: string, type: string, size = 10) => {
  const result = new File([], name, { type });
  // a real 200 MB buffer would make the size limit tests slow
  Object.defineProperty(result, "size", { value: size });
  return result;
};

describe("detectAudioType", () => {
  it.each([
    ["a.mp3", "audio/mpeg", "audio/mpeg"],
    ["a.mp3", "audio/mp3", "audio/mpeg"],
    ["a.wav", "AUDIO/X-WAV", "audio/wav"],
    ["a.M4A", "", "audio/mp4"],
    ["a.flac", "application/octet-stream", "audio/flac"],
  ])("reads %s with type %j as %s", (name, type, expected) => {
    expect(detectAudioType(file(name, type))).toBe(expected);
  });

  it("refuses other files", () => {
    expect(detectAudioType(file("notes.txt", "text/plain"))).toBeNull();
    expect(detectAudioType(file("noextension", ""))).toBeNull();
  });
});

describe("checkAudioFile", () => {
  it("accepts a file exactly at the limit", () => {
    expect(checkAudioFile(file("a.mp3", "audio/mpeg", MAX_AUDIO_BYTES))).toBeNull();
  });

  it.each([
    [file("a.mp3", "audio/mpeg", 0), "empty"],
    [file("a.mp3", "audio/mpeg", MAX_AUDIO_BYTES + 1), "200 MB"],
    [file("a.txt", "text/plain"), "Use an MP3"],
  ])("explains why a file is refused", (input, message) => {
    expect(checkAudioFile(input)).toContain(message);
  });
});

describe("checkArtworkFile", () => {
  it("accepts an image exactly at the limit", () => {
    expect(checkArtworkFile(file("a.png", "image/png", MAX_ARTWORK_BYTES))).toBeNull();
  });

  it("refuses other types and larger images", () => {
    expect(checkArtworkFile(file("a.gif", "image/gif"))).toContain("JPEG");
    expect(
      checkArtworkFile(file("a.png", "image/png", MAX_ARTWORK_BYTES + 1)),
    ).toContain("5 MB");
  });
});

describe("titleFromFileName", () => {
  it.each([
    ["My Song.mp3", "My Song"],
    ["v1.2 mix.wav", "v1.2 mix"],
    [".hidden", ".hidden"],
    ["   ", "Untitled"],
  ])("turns %j into %j", (name, title) => {
    expect(titleFromFileName(name)).toBe(title);
  });

  it("cuts a long name to the title limit", () => {
    expect(titleFromFileName("a".repeat(300))).toHaveLength(MAX_TITLE_LENGTH);
  });
});
