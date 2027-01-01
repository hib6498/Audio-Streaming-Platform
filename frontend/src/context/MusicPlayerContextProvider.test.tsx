import { act, renderHook, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Track } from "@/api/types";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import usePlayerMeter from "@/hooks/usePlayerMeter";
import { api, problem, server } from "@/test/server";
import { MusicPlayerProvider } from "./MusicPlayerContextProvider";

let audios: FakeAudio[];

/** jsdom cannot play media, so tests drive the element's events themselves. */
class FakeAudio extends EventTarget {
  src = "";
  currentTime = 0;
  duration = 100;
  volume = 1;
  seeking = false;
  constructor() {
    super();
    audios.push(this);
  }
  load = vi.fn();
  play = vi.fn(async () => void this.dispatchEvent(new Event("play")));
  pause = vi.fn(() => void this.dispatchEvent(new Event("pause")));
  fire(type: string) {
    this.dispatchEvent(new Event(type));
  }
}

const track = (trackId: number) => ({ trackId, title: `Track ${trackId}` }) as Track;

let streams: number;
let plays: number[];
let lifetimeMs: number;

beforeEach(() => {
  audios = [];
  streams = 0;
  plays = [];
  lifetimeMs = 20 * 60_000;
  vi.stubGlobal("Audio", FakeAudio);
  server.use(
    http.get(api("/tracks/:id/stream-url"), ({ params }) => {
      if (params.id === "404") return problem(404, "TRACK_NOT_FOUND");
      streams += 1;
      return HttpResponse.json({
        url: `https://media.test/${params.id}/${streams}`,
        expiresAt: new Date(Date.now() + lifetimeMs).toISOString(),
      });
    }),
    http.post(api("/plays"), async ({ request }) => {
      plays.push(((await request.json()) as { trackId: number }).trackId);
      return new HttpResponse(null, { status: 204 });
    }),
  );
});

const renderPlayer = () => {
  const { result } = renderHook(() => ({ ...useMusicPlayer(), ...usePlayerMeter() }), {
    wrapper: MusicPlayerProvider,
  });
  return { result, audio: audios[0] };
};

describe("MusicPlayerProvider", () => {
  it("does not re-render player consumers as playback advances", async () => {
    let renders = 0;
    const { result } = renderHook(
      () => {
        renders += 1;
        return useMusicPlayer();
      },
      { wrapper: MusicPlayerProvider },
    );
    await act(() => result.current.play(track(1)));
    const before = renders;

    act(() => {
      audios[0].currentTime = 1;
      audios[0].fire("timeupdate");
      result.current.setVolume(0.3);
    });

    expect(renders).toBe(before);
    expect(audios).toHaveLength(1);
  });

  it("plays, pauses, seeks and changes volume", async () => {
    const { result, audio } = renderPlayer();
    await act(() => result.current.play(track(1)));
    expect(audio.src).toBe("https://media.test/1/1");
    expect(result.current.playing).toBe(true);

    act(() => result.current.toggle());
    expect(result.current.playing).toBe(false);
    act(() => result.current.toggle());
    act(() => result.current.pause());
    expect(result.current.playing).toBe(false);

    act(() => {
      audio.fire("loadedmetadata");
      result.current.seek(40);
      result.current.setVolume(0.5);
    });
    expect(result.current).toMatchObject({ duration: 100, currentTime: 40, volume: 0.5 });
  });

  it("reports a listen once", async () => {
    const { result, audio } = renderPlayer();
    await act(() => result.current.play(track(1)));
    act(() => {
      for (let second = 0; second <= 45; second += 1) {
        audio.currentTime = second;
        audio.fire("timeupdate");
      }
    });
    await waitFor(() => expect(plays).toEqual([1]));
  });

  it("moves through the queue and back", async () => {
    const { result, audio } = renderPlayer();
    await act(() => result.current.play(track(1)));
    act(() => {
      result.current.addToQueue(track(3));
      result.current.queueNext(track(2));
    });

    await act(async () => audio.fire("ended"));
    await waitFor(() => expect(result.current.track?.trackId).toBe(2));
    expect(result.current.hasPrevious).toBe(true);

    await act(() => result.current.previous());
    expect(result.current.track?.trackId).toBe(1);
    expect(result.current.upNext.map((e) => e.track.trackId)).toEqual([2, 3]);
  });

  it("restarts instead of going back once a track is under way", async () => {
    const { result, audio } = renderPlayer();
    await act(() => result.current.play(track(1)));
    await act(() => result.current.play(track(2)));
    audio.currentTime = 10;
    await act(() => result.current.previous());
    expect(audio.currentTime).toBe(0);
    expect(result.current.track?.trackId).toBe(2);
  });

  it("edits the queue and plays a chosen entry", async () => {
    const { result } = renderPlayer();
    act(() => [1, 2, 3].forEach((id) => result.current.addToQueue(track(id))));
    const [first, second, third] = result.current.upNext;

    act(() => {
      result.current.moveInQueue(third.key, -2);
      result.current.removeFromQueue(first.key);
    });
    await act(() => result.current.playFromQueue(second.key));
    expect(result.current.track?.trackId).toBe(2);
    expect(result.current.upNext.map((e) => e.track.trackId)).toEqual([3]);

    act(() => result.current.clearQueue());
    expect(result.current.upNext).toEqual([]);
  });

  it("passes over a queued track that can no longer play", async () => {
    const { result } = renderPlayer();
    act(() => [404, 2].forEach((id) => result.current.addToQueue(track(id))));
    await act(() => result.current.next());
    expect(result.current.track?.trackId).toBe(2);
  });

  it("fetches a fresh URL once when the stream fails", async () => {
    const { result, audio } = renderPlayer();
    await act(() => result.current.play(track(1)));
    audio.currentTime = 25;

    act(() => audio.fire("error"));
    await waitFor(() => expect(audio.src).toBe("https://media.test/1/2"));
    audio.currentTime = 0;
    act(() => audio.fire("loadedmetadata"));
    expect(audio.currentTime).toBe(25);

    act(() => audio.fire("error"));
    expect(result.current.error).toBe("Playback failed.");
  });

  it("fetches a fresh URL when resuming an expired one", async () => {
    lifetimeMs = 0;
    const { result, audio } = renderPlayer();
    await act(() => result.current.play(track(1)));
    act(() => result.current.pause());
    act(() => result.current.toggle());
    await waitFor(() => expect(audio.src).toBe("https://media.test/1/2"));
  });
});
