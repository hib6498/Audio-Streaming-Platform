import { useEffect, useRef, useState, type FormEvent } from "react";
import { Link, useNavigate } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import BrandMark from "@/components/BrandMark";
import CloseButton from "@/components/CloseButton";
import LabelInput from "@/components/LabelInput";
import ArtistPicker from "@/components/ArtistPicker";
import ActionButton from "@/components/ActionButton";
import FieldError from "@/components/FieldError";
import Icon from "@/components/Icon";
import { StateMessage } from "@/components/State";
import useAuth from "@/hooks/useAuth";
import type { UserRef } from "@/api/types";
import { fieldErrors, messageFor } from "@/api/errors";
import {
  getTrack,
  updateTrack,
  uploadArtwork,
} from "@/services/trackService";
import {
  ARTWORK_TYPES,
  MAX_TITLE_LENGTH,
  checkArtworkFile,
  titleFromFileName,
} from "@/utils/uploadRules";
import FileDragAndDrop from "./FileDragAndDrop";
import useTrackUpload from "./useTrackUpload";

const POLL_MS = 3000;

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

  const [artists, setArtists] = useState<UserRef[]>([]);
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
    setArtists([]);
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
    const nextErrors = { title: title ? undefined : "Enter a track name." };
    setErrors(nextErrors);
    if (nextErrors.title) return;

    setSaving(true);
    setFormMessage(null);
    setSaved(false);
    try {
      await updateTrack(trackId, {
        title,
        featuredArtistIds: artists.map((a) => a.userId),
      });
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

  const statusLine = (() => {
    if (phase.kind === "uploading")
      return (
        <div className="mt-1.5 flex items-center gap-3">
          <progress
            value={Math.round(phase.progress * 100)}
            max={100}
            aria-label="Upload progress"
            className="h-2 flex-1"
          />
          <span className="shrink-0 text-xs text-fg-muted">
            {Math.round(phase.progress * 100)}%
          </span>
        </div>
      );
    if (phase.kind === "completing")
      return <p className="mt-1 text-sm text-fg-muted">Finishing...</p>;
    if (phase.kind === "error")
      return <FieldError className="mt-1">{phase.message}</FieldError>;
    if (phase.kind === "sent" && track.isError)
      return (
        <FieldError className="mt-1">
          Could not check the processing status.
        </FieldError>
      );
    if (phase.kind === "sent" && status === "READY")
      return (
        <p className="mt-1 flex items-center gap-1.5 text-sm text-success">
          <Icon name="check" className="size-4" />
          Your track is ready to play.
        </p>
      );
    if (phase.kind === "sent" && status === "FAILED")
      return (
        <FieldError className="mt-1">
          Processing failed
          {track.data?.failureReason ? `: ${track.data.failureReason}` : "."}
        </FieldError>
      );
    if (phase.kind === "sent")
      return (
        <p className="mt-1 text-sm text-fg-muted">
          Uploaded. {status === "ENCODING" ? "Processing the audio..." : "Processing..."}
        </p>
      );
    return null;
  })();

  return (
    <div className="min-h-full">
      <header className="sticky top-0 z-10 border-b border-line bg-canvas/85 backdrop-blur-xl">
        <div className="mx-auto flex h-16 max-w-5xl items-center gap-3 px-4 sm:px-6">
          <BrandMark to="/" iconClassName="size-8" />
          <span aria-hidden="true" className="h-5 w-px bg-line-strong" />
          <p className="font-display text-lg font-bold">Upload</p>
          <CloseButton
            onClick={() => navigate(-1)}
            className="ml-auto border border-line-strong"
          />
        </div>
      </header>

      <main className="mx-auto max-w-5xl px-4 py-8 sm:px-6">
        {isReady && !user ? (
          <StateMessage
            icon="upload"
            title="Log in to upload"
            action={
              <p className="text-fg-muted">
                <Link to="/login" className="font-semibold text-accent underline underline-offset-4">
                  Log in
                </Link>{" "}
                or{" "}
                <Link to="/register" className="font-semibold text-accent underline underline-offset-4">
                  create an account
                </Link>{" "}
                to share your tracks.
              </p>
            }
          />
        ) : !file ? (
          <section className="animate-rise">
            <h1 className="font-display text-3xl font-extrabold sm:text-4xl">
              Upload your audio
            </h1>
            <p className="mt-2 max-w-prose text-fg-muted">
              Use MP3, OGG, FLAC, WAV, M4A/MP4, AAC or Opus. The maximum file
              size is 200 MB.
            </p>
            <FileDragAndDrop onFileSelected={onFileSelected} />
          </section>
        ) : (
          <form
            onSubmit={onSubmit}
            noValidate
            className="flex animate-rise flex-col gap-8"
          >
            <h1 className="font-display text-3xl font-extrabold sm:text-4xl">
              Track details
            </h1>

            <div
              role="status"
              className="flex items-center gap-4 rounded-card border border-line bg-panel px-4 py-3"
            >
              <span
                aria-hidden="true"
                className="flex size-11 shrink-0 items-center justify-center rounded-lg bg-accent-soft text-accent"
              >
                <Icon name="note" />
              </span>
              <div className="min-w-0 flex-1">
                <p className="truncate font-semibold">{file.name}</p>
                {statusLine}
              </div>
              {(phase.kind === "error" || status === "FAILED") && (
                <ActionButton
                  variant="secondary"
                  onClick={() => (file ? onFileSelected(file) : startOver())}
                  className="min-h-10 w-fit shrink-0 px-4 text-sm"
                >
                  Try again
                </ActionButton>
              )}
            </div>

            <div className="flex flex-col gap-8 md:flex-row lg:gap-14">
              <div className="w-full max-w-sm shrink-0 md:w-80">
                <button
                  type="button"
                  onClick={() => artworkInputRef.current?.click()}
                  aria-label={artwork ? "Change artwork" : "Add artwork"}
                  className="group block aspect-square w-full overflow-hidden rounded-card"
                >
                  {artworkPreview ? (
                    <span className="relative block size-full">
                      <img
                        src={artworkPreview}
                        alt="Selected artwork"
                        className="size-full object-cover"
                      />
                      <span className="absolute inset-0 flex items-center justify-center bg-canvas/60 font-semibold opacity-0 transition-opacity group-hover:opacity-100 group-focus-visible:opacity-100 pointer-coarse:opacity-100">
                        Change artwork
                      </span>
                    </span>
                  ) : (
                    <span className="flex size-full flex-col items-center justify-center gap-2 rounded-card border-2 border-dashed border-line-strong text-fg-muted transition-colors group-hover:border-accent group-hover:text-fg">
                      <Icon name="camera" className="size-9" />
                      <span className="font-semibold">Add artwork</span>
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
                <p className="mt-2 text-xs text-fg-subtle">
                  JPEG, PNG or WebP, up to 5 MB.
                </p>
                {artworkError && <FieldError>{artworkError}</FieldError>}
              </div>

              <div className="flex w-full flex-col gap-4">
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
                <ArtistPicker
                  selected={artists}
                  onChange={(next) => {
                    setArtists(next);
                    setSaved(false);
                    setErrors((prev) => ({ ...prev, artists: undefined }));
                  }}
                  ownerId={user?.userId}
                  error={errors.artists}
                />
                {formMessage && <FieldError>{formMessage}</FieldError>}
                <div role="status">
                  {saved && (
                    <p className="flex items-center gap-1.5 text-success">
                      <Icon name="check" className="size-4" />
                      Saved
                    </p>
                  )}
                </div>
                <div className="flex flex-wrap items-center gap-3">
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
                      className="font-semibold text-accent underline underline-offset-4"
                    >
                      View your tracks
                    </Link>
                  )}
                  {phase.kind !== "uploading" && (
                    <ActionButton
                      variant="ghost"
                      onClick={startOver}
                      className="w-fit"
                    >
                      Upload another file
                    </ActionButton>
                  )}
                </div>
              </div>
            </div>
          </form>
        )}
      </main>
    </div>
  );
};

export default Upload;
