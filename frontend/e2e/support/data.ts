export const png = Buffer.from(
  "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==",
  "base64",
);

/** A silent 8 kHz mono WAV file. */
export const wav = (seconds: number) => {
  const length = Math.round(8000 * seconds);
  const file = Buffer.alloc(44 + length, 128);
  file.write("RIFF", 0);
  file.writeUInt32LE(36 + length, 4);
  file.write("WAVEfmt ", 8);
  file.writeUInt32LE(16, 16);
  file.writeUInt16LE(1, 20);
  file.writeUInt16LE(1, 22);
  file.writeUInt32LE(8000, 24);
  file.writeUInt32LE(8000, 28);
  file.writeUInt16LE(1, 32);
  file.writeUInt16LE(8, 34);
  file.write("data", 36);
  file.writeUInt32LE(length, 40);
  return file;
};

export const ada = { userId: 7, displayName: "Ada", avatarUrl: "/api/v1/users/7/avatar" };
export const bo = { userId: 9, displayName: "Bo", avatarUrl: "/api/v1/users/9/avatar" };

export const cachedAda = { ...ada, username: "ada", email: "ada@example.com", description: null };

export const makeTrack = (n: number, extra: Record<string, unknown> = {}) => ({
  trackId: n,
  title: `Track ${n}`,
  status: "READY",
  createdAt: `2026-12-01T10:15:${String(n).padStart(2, "0")}.123Z`,
  owner: n % 2 ? ada : bo,
  featuredArtists: n % 3 === 0 ? [bo] : [],
  artworkUrl: `/api/v1/tracks/${n}/artwork`,
  failureReason: null,
  ...extra,
});

export const readyTracks = Array.from({ length: 25 }, (_, i) => makeTrack(25 - i));

export const playlist = {
  playlistId: 5,
  title: "Road trip",
  description: "Long drives",
  owner: ada,
  createdAt: "2026-12-01T10:15:30Z",
  artworkUrl: "/api/v1/playlists/5/artwork",
};
