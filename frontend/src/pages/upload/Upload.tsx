import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import BrandMark from "@/components/BrandMark";
import CloseButton from "@/components/CloseButton";
import LabelInput from "@/components/LabelInput";
import ActionButton from "@/components/ActionButton";
import useAuth from "@/hooks/useAuth";
import { fieldErrors, messageFor } from "@/api/errors";
import {
  getTrack,
  updateTrack,
  uploadArtwork,
} from "@/services/trackService";
import {
  ARTWORK_TYPES,
  MAX_FEATURED_ARTISTS,
  MAX_TITLE_LENGTH,
  checkArtworkFile,
  titleFromFileName,
} from "@/utils/uploadRules";
import FileDragAndDrop from "./FileDragAndDrop";
import useTrackUpload from "./useTrackUpload";

const POLL_MS = 3000;

/** Parses "9, 12" into ids. Returns a message when the list breaks a contract rule. */
const parseArtistIds = (
  raw: string,
  ownerId: number | undefined,
): { ids: number[]; error?: string } => {
  const parts = raw
    .split(",")
    .map((part) => part.trim())
    .filter((part) => part !== "");
  const ids = parts.map(Number);

  if (ids.some((id) => !Number.isInteger(id) || id < 1)) {
    return { ids: [], error: "Use whole numbers separated by commas." };
  }
  if (new Set(ids).size !== ids.length) {
    return { ids: [], error: "Each artist id can only appear once." };
  }
  if (ids.length > MAX_FEATURED_ARTISTS) {
    return { ids: [], error: `At most ${MAX_FEATURED_ARTISTS} featured artists.` };
  }
  if (ownerId !== undefined && ids.includes(ownerId)) {
    return { ids: [], error: "You are already the owner of this track." };
  }
  return { ids };
};

const Upload: React.FC = () => {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { user, isReady } = useAuth();
  const { phase, trackId, start, reset } = useTrackUpload();

  const [file, setFile] = useState<File | null>(null);
  const [artwork, setArtwork] = useState<File | null>(null);
  const [artworkPreview, setArtworkPreview] = useState<string | null>(null);
  const [artworkError, setArtworkError] = useState<string | null>(null);
  const artworkInputRef = useRef<HTMLInputElement>(null);

  const [errors, setErrors] = useState<{ title?: string; artists?: string }>({});
  const [formMessage, setFormMessage] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [saved, setSaved] = useState(false);

  // Release the preview's object URL when it is replaced or the page closes.
  useEffect(() => {
    return () => {
      if (artworkPreview) URL.revokeObjectURL(artworkPreview);
    };
  }, [artworkPreview]);

  // After the file is stored, transcoding runs on the server: poll until READY or FAILED.
  const track = useQuery({
    queryKey: ["upload-track", trackId],
    queryFn: () => getTrack(trackId as number),
    enabled: trackId !== null && phase.kind === "sent",
    refetchInterval: (query) => {
      const status = query.state.data?.status;
      return status === "READY" || status === "FAILED" ? false : POLL_MS;
    },
  });

  const onFileSelected = (selected: File) => {
    setFile(selected);
    setSaved(false);
    setFormMessage(null);
    void start(selected);
  };

  const startOver = () => {
    reset();
    setFile(null);
    setArtwork(null);
    setArtworkPreview(null);
    setSaved(false);
    setErrors({});
    setFormMessage(null);
  };

  const onArtworkChange = (selected: File | undefined) => {
    if (!selected) return;
    const problem = checkArtworkFile(selected);
    setArtworkError(problem);
    if (problem) return;
    setArtwork(selected);
    setArtworkPreview(URL.createObjectURL(selected));
  };

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (trackId === null) return;
    const form = new FormData(event.currentTarget);

    const title = String(form.get("title") ?? "").trim();
    const { ids, error: artistsError } = parseArtistIds(
      String(form.get("artist_ids") ?? ""),
      user?.userId,
    );
    const nextErrors = {
      title: title ? undefined : "Enter a track name.",
      artists: artistsError,
    };
    setErrors(nextErrors);
    if (nextErrors.title || nextErrors.artists) return;

    setSaving(true);
    setFormMessage(null);
    setSaved(false);
    try {
      await updateTrack(trackId, { title, featuredArtistIds: ids });
      if (artwork) await uploadArtwork(trackId, artwork);
      await queryClient.invalidateQueries({ queryKey: ["upload-track"] });
      await queryClient.invalidateQueries({ queryKey: ["tracks"] });
      await queryClient.invalidateQueries({ queryKey: ["my-tracks"] });
      setSaved(true);
    } catch (error) {
      const fields = fieldErrors(error);
      const artistsField = Object.entries(fields).find(([name]) =>
        name.startsWith("featuredArtistIds"),
      )?.[1];
      if (fields.title || artistsField) {
        setErrors({ title: fields.title, artists: artistsField });
      }
      setFormMessage(messageFor(error, "Could not save the track details."));
    } finally {
      setSaving(false);
    }
  };

  const status = track.data?.status;
  const busy = phase.kind === "uploading" || phase.kind === "completing";

  return (
    <div>
      <section className="px-4 py-1.5 bg-black">
        <div className="flex items-center">
          <BrandMark to="/" iconClassName="size-8" />
          <p className="font-bold text-xl px-2">Upload</p>
          <CloseButton
            onClick={() => navigate(-1)}
            className="size-12 ml-auto hover:bg-gray-900 rounded-full p-2 cursor-pointer duration-200 border border-gray-500"
          />
        </div>
      </section>

      {isReady && !user ? (
        <section className="my-8 px-5 max-w-5xl mx-auto">
          <h1 className="text-3xl font-bold tracking-tight py-3">
            Log in to upload
          </h1>
          <p>
            <Link to="/login" className="underline">
              Log in
            </Link>{" "}
            or{" "}
            <Link to="/register" className="underline">
              create an account
            </Link>{" "}
            to upload tracks.
          </p>
        </section>
      ) : !file ? (
        <section className="my-2 px-5 max-w-5xl mx-auto">
          <h1 className="text-3xl font-bold tracking-tight py-3">
            Upload your audio files
          </h1>
          <p className="pt-1">
            Use MP3, OGG, FLAC, WAV, M4A/MP4, AAC or Opus. The maximum file
            size is 200 MB.
          </p>
          <FileDragAndDrop onFileSelected={onFileSelected} />
        </section>
      ) : (
        <form
          onSubmit={onSubmit}
          noValidate
          className="my-8 px-5 max-w-5xl mx-auto flex flex-col gap-6"
        >
          <h1 className="text-3xl font-bold tracking-tight">Track info</h1>

          <div
            role="status"
            className="flex items-center gap-3 bg-white/5 border border-white/10 rounded-lg px-4 py-3"
          >
            <div
              aria-hidden="true"
              className="size-10 bg-white/10 rounded flex items-center justify-center shrink-0"
            >
              🎵
            </div>
            <div className="flex flex-col flex-1 min-w-0">
              <span className="text-sm font-medium truncate">{file.name}</span>
              {phase.kind === "uploading" && (
                <div className="flex items-center gap-2 mt-1">
                  <progress
                    value={Math.round(phase.progress * 100)}
                    max={100}
                    aria-label="Upload progress"
                    className="flex-1 h-2 accent-accent"
                  />
                  <span className="text-xs text-white/70 shrink-0">
                    Uploading {Math.round(phase.progress * 100)}%
                  </span>
                </div>
              )}
              {phase.kind === "completing" && (
                <span className="text-xs text-white/70 mt-1">Finishing...</span>
              )}
              {phase.kind === "sent" && !status && (
                <span className="text-xs text-white/70 mt-1">
                  ✓ Uploaded. Processing...
                </span>
              )}
              {phase.kind === "sent" && status === "ENCODING" && (
                <span className="text-xs text-white/70 mt-1">
                  ✓ Uploaded. Processing the audio...
                </span>
              )}
              {phase.kind === "sent" && status === "READY" && (
                <span className="text-xs text-green-400 mt-1">
                  ✓ Your track is ready to play.
                </span>
              )}
              {phase.kind === "sent" && status === "FAILED" && (
                <span className="text-xs text-red-400 mt-1">
                  ✗ Processing failed
                  {track.data?.failureReason
                    ? `: ${track.data.failureReason}`
                    : "."}
                </span>
              )}
              {phase.kind === "sent" && track.isError && (
                <span className="text-xs text-red-400 mt-1">
                  Could not check the processing status.
                </span>
              )}
              {phase.kind === "error" && (
                <span className="text-xs text-red-400 mt-1">
                  ✗ {phase.message}
                </span>
              )}
            </div>
            {(phase.kind === "error" || status === "FAILED") && (
              <ActionButton
                type="button"
                onClick={() => (file ? onFileSelected(file) : startOver())}
                className="w-fit px-4 text-sm shrink-0"
              >
                Try again
              </ActionButton>
            )}
          </div>

          <div className="flex flex-col md:flex-row gap-8 lg:gap-26">
            <div className="w-full max-w-125 md:w-125 shrink-0">
              <button
                type="button"
                onClick={() => artworkInputRef.current?.click()}
                aria-label={artwork ? "Change artwork" : "Add artwork"}
                className="block w-full aspect-square cursor-pointer focus-visible:outline-2 focus-visible:outline-accent"
              >
                {artworkPreview ? (
                  <img
                    src={artworkPreview}
                    alt="Selected artwork"
                    className="size-full object-cover"
                  />
                ) : (
                  <span className="size-full border-dashed border hover:border-white duration-200 flex flex-col items-center justify-center text-white/70">
                    <span
                      aria-hidden="true"
                      className="block text-center w-full text-5xl font-extralight"
                    >
                      +
                    </span>
                    Add artwork
                  </span>
                )}
              </button>
              <input
                ref={artworkInputRef}
                onChange={(e) => {
                  onArtworkChange(e.currentTarget.files?.[0]);
                  e.currentTarget.value = "";
                }}
                className="hidden"
                type="file"
                name="artwork"
                accept={ARTWORK_TYPES.join(",")}
                aria-label="Artwork image"
              />
              <p className="text-xs text-white/70 mt-2">
                JPEG, PNG or WebP, up to 5 MB.
              </p>
              {artworkError && (
                <p role="alert" className="text-sm text-red-400">
                  {artworkError}
                </p>
              )}
            </div>

            <div className="w-full flex flex-col gap-3">
              <LabelInput
                label="Track name"
                name="title"
                error={errors.title}
                inputProps={{
                  value: titleFromFileName(file.name),
                  maxLength: MAX_TITLE_LENGTH,
                  required: true,
                }}
              />
              <LabelInput
                name="artist_ids"
                label="Featured artist ids (separate by commas)"
                error={errors.artists}
                inputProps={{ inputMode: "numeric", autoComplete: "off" }}
              />
              {formMessage && (
                <p role="alert" className="text-red-400">
                  {formMessage}
                </p>
              )}
              <div role="status">
                {saved && <p className="text-green-400">✓ Saved</p>}
              </div>
              <div className="flex gap-3 flex-wrap">
                <ActionButton
                  type="submit"
                  className="w-fit px-8"
                  disabled={phase.kind !== "sent" || saving}
                >
                  {busy ? "Uploading..." : saving ? "Saving..." : "Save details"}
                </ActionButton>
                {status === "READY" && user && (
                  <Link
                    to={`/user/${user.userId}`}
                    className="underline self-center"
                  >
                    View your tracks
                  </Link>
                )}
                {phase.kind !== "uploading" && (
                  <button
                    type="button"
                    onClick={startOver}
                    className="underline self-center cursor-pointer"
                  >
                    Upload another file
                  </button>
                )}
              </div>
            </div>
          </div>
        </form>
      )}
    </div>
  );
};

export default Upload;
