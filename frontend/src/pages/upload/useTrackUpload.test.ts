import { act, renderHook } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { describe, expect, it } from "vitest";
import { api, problem, server } from "@/test/server";
import useTrackUpload from "./useTrackUpload";

const song = () => new File(["audio"], "Song.mp3", { type: "audio/mpeg" });

const created = http.post(api("/uploads"), () =>
  HttpResponse.json({
    uploadId: 5,
    trackId: 9,
    uploadUrl: "https://storage.test/object",
    headers: {},
  }),
);
const stored = http.put("https://storage.test/object", () => new HttpResponse());
const completed = http.post(api("/uploads/5/complete"), () =>
  HttpResponse.json({}, { status: 202 }),
);

const upload = async (file: File) => {
  const view = renderHook(() => useTrackUpload());
  await act(() => view.result.current.start(file));
  return view.result;
};

describe("useTrackUpload", () => {
  it("creates, stores and completes an upload", async () => {
    server.use(created, stored, completed);
    const result = await upload(song());
    expect(result.current.phase).toEqual({ kind: "sent" });
    expect(result.current.trackId).toBe(9);

    act(() => result.current.reset());
    expect(result.current.phase).toEqual({ kind: "idle" });
    expect(result.current.trackId).toBeNull();
  });

  it("refuses a bad file without calling the server", async () => {
    const result = await upload(new File(["x"], "a.txt", { type: "text/plain" }));
    expect(result.current.phase.kind).toBe("error");
    expect(result.current.trackId).toBeNull();
  });

  it("says when storage refused the file", async () => {
    server.use(
      created,
      http.put("https://storage.test/object", () => new HttpResponse(null, { status: 403 })),
    );
    const result = await upload(song());
    expect(result.current.phase).toEqual({
      kind: "error",
      message: "The file could not be stored. Please try again.",
    });
  });

  it("reports a failure to create the upload", async () => {
    server.use(http.post(api("/uploads"), () => problem(500, "BROKEN")));
    const result = await upload(song());
    expect(result.current.phase.kind).toBe("error");
  });
});
