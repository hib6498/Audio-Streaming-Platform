/** Limits and allowed types from API Contract v1, section 4.1 and 4.2. */

export const AUDIO_TYPES = [
  "audio/mpeg",
  "audio/ogg",
  "audio/flac",
  "audio/wav",
  "audio/mp4",
  "audio/aac",
  "audio/opus",
] as const;

export const MAX_AUDIO_BYTES = 209_715_200; // 200 MB
export const MAX_TITLE_LENGTH = 255;

export const ARTWORK_TYPES = ["image/jpeg", "image/png", "image/webp"] as const;
export const MAX_ARTWORK_BYTES = 5_242_880; // 5 MB
export const MAX_FEATURED_ARTISTS = 10;

/** Browsers report many audio types under other names. */
const ALIASES: Record<string, string> = {
  "audio/mp3": "audio/mpeg",
  "audio/x-mpeg": "audio/mpeg",
  "audio/x-wav": "audio/wav",
  "audio/wave": "audio/wav",
  "audio/vnd.wave": "audio/wav",
  "audio/x-flac": "audio/flac",
  "audio/x-m4a": "audio/mp4",
  "audio/m4a": "audio/mp4",
  "audio/x-aac": "audio/aac",
};

/** Some browsers send an empty type, so fall back to the file extension. */
const BY_EXTENSION: Record<string, string> = {
  mp3: "audio/mpeg",
  ogg: "audio/ogg",
  oga: "audio/ogg",
  flac: "audio/flac",
  wav: "audio/wav",
  m4a: "audio/mp4",
  mp4: "audio/mp4",
  aac: "audio/aac",
  opus: "audio/opus",
};

const isAllowed = (type: string): boolean =>
  (AUDIO_TYPES as readonly string[]).includes(type);

/** The contract content type for a file, or `null` if it is not allowed. */
export const detectAudioType = (file: File): string | null => {
  const declared = file.type.toLowerCase();
  const normalised = ALIASES[declared] ?? declared;
  if (isAllowed(normalised)) return normalised;

  const extension = file.name.split(".").pop()?.toLowerCase() ?? "";
  const fromExtension = BY_EXTENSION[extension];
  return fromExtension && isAllowed(fromExtension) ? fromExtension : null;
};

/** `null` when the file may be uploaded, otherwise a message for the user. */
export const checkAudioFile = (file: File): string | null => {
  if (file.size < 1) return "That file is empty.";
  if (file.size > MAX_AUDIO_BYTES) {
    return "That file is larger than 200 MB.";
  }
  if (!detectAudioType(file)) {
    return "Use an MP3, OGG, FLAC, WAV, M4A/MP4, AAC or Opus file.";
  }
  return null;
};

/** `null` when the image may be uploaded as artwork. */
export const checkArtworkFile = (file: File): string | null => {
  if (!(ARTWORK_TYPES as readonly string[]).includes(file.type)) {
    return "Artwork must be a JPEG, PNG or WebP image.";
  }
  if (file.size > MAX_ARTWORK_BYTES) return "Artwork must be 5 MB or smaller.";
  return null;
};

export const titleFromFileName = (name: string): string => {
  const dot = name.lastIndexOf(".");
  const base = (dot > 0 ? name.slice(0, dot) : name).trim();
  return (base || "Untitled").slice(0, MAX_TITLE_LENGTH);
};

/**
 * Parses "9, 12" into ids and checks the contract's rules: whole numbers, no
 * repeats, at most 10, and never the owner. Returns a message on a problem.
 */
export const parseArtistIds = (
  raw: string,
  ownerId: number | undefined,
): { ids: number[]; error?: string } => {
  const ids = raw
    .split(",")
    .map((part) => part.trim())
    .filter((part) => part !== "")
    .map(Number);

  if (ids.some((id) => !Number.isInteger(id) || id < 1)) {
    return { ids: [], error: "Use whole numbers separated by commas." };
  }
  if (new Set(ids).size !== ids.length) {
    return { ids: [], error: "Each artist id can only appear once." };
  }
  if (ids.length > MAX_FEATURED_ARTISTS) {
    return {
      ids: [],
      error: `At most ${MAX_FEATURED_ARTISTS} featured artists.`,
    };
  }
  if (ownerId !== undefined && ids.includes(ownerId)) {
    return { ids: [], error: "You are already the owner of this track." };
  }
  return { ids };
};
