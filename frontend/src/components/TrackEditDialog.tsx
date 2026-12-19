import { useState, type FormEvent } from "react";
import type { Track } from "@/api/types";
import { fieldErrors, messageFor } from "@/api/errors";
import { updateTrack, uploadArtwork } from "@/services/trackService";
import useRefreshTrackLists from "@/hooks/useRefreshTrackLists";
import {
  ARTWORK_TYPES,
  MAX_TITLE_LENGTH,
  checkArtworkFile,
  parseArtistIds,
} from "@/utils/uploadRules";
import ActionButton from "./ActionButton";
import LabelInput from "./LabelInput";
import Modal from "./Modal";
import FieldError from "./FieldError";

interface TrackEditDialogProps {
  track: Track;
  onClose: () => void;
}

/** `PATCH /tracks/{id}` (title, featured artists) and `PUT /tracks/{id}/artwork`. */
const TrackEditDialog: React.FC<TrackEditDialogProps> = ({ track, onClose }) => {
  const refreshTrackLists = useRefreshTrackLists();
  const [artwork, setArtwork] = useState<File | null>(null);
  const [errors, setErrors] = useState<{
    title?: string;
    artists?: string;
    artwork?: string;
  }>({});
  const [message, setMessage] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const title = String(form.get("title") ?? "").trim();
    const { ids, error: artistsError } = parseArtistIds(
      String(form.get("artist_ids") ?? ""),
      track.owner.userId,
    );

    const next = {
      title: title ? undefined : "Enter a track name.",
      artists: artistsError,
      artwork: errors.artwork,
    };
    setErrors(next);
    if (next.title || next.artists || next.artwork) return;

    setSaving(true);
    setMessage(null);
    try {
      await updateTrack(track.trackId, { title, featuredArtistIds: ids });
      if (artwork) await uploadArtwork(track.trackId, artwork);
      await refreshTrackLists();
      onClose();
    } catch (error) {
      const fields = fieldErrors(error);
      const artistsField = Object.entries(fields).find(([name]) =>
        name.startsWith("featuredArtistIds"),
      )?.[1];
      setErrors({ title: fields.title, artists: artistsField, artwork: fields.file });
      setMessage(messageFor(error, "Could not save the changes."));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal title="Edit track" onClose={onClose}>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3">
        <LabelInput
          name="title"
          label="Track name"
          error={errors.title}
          inputProps={{
            value: track.title,
            maxLength: MAX_TITLE_LENGTH,
            required: true,
          }}
        />
        <LabelInput
          name="artist_ids"
          label="Featured artist ids (separate by commas)"
          error={errors.artists}
          inputProps={{
            value: track.featuredArtists.map((a) => a.userId).join(", "),
            inputMode: "numeric",
            autoComplete: "off",
          }}
        />
        <div className="flex flex-col gap-1.5">
          <label htmlFor="edit-artwork" className="text-sm font-semibold text-fg-muted">
            Replace artwork (JPEG, PNG or WebP, up to 5 MB)
          </label>
          <input
            id="edit-artwork"
            name="artwork"
            type="file"
            accept={ARTWORK_TYPES.join(",")}
            aria-invalid={errors.artwork ? true : undefined}
            aria-describedby={errors.artwork ? "edit-artwork-error" : undefined}
            onChange={(e) => {
              const file = e.currentTarget.files?.[0] ?? null;
              const problem = file ? checkArtworkFile(file) : null;
              setArtwork(problem ? null : file);
              setErrors((prev) => ({ ...prev, artwork: problem ?? undefined }));
            }}
            className="block w-full text-sm text-fg-muted file:mr-3 file:rounded-full file:border-0 file:bg-raised file:px-4 file:py-2 file:font-semibold file:text-fg hover:file:bg-hover"
          />
          {errors.artwork && (
            <FieldError id="edit-artwork-error">{errors.artwork}</FieldError>
          )}
        </div>
        {message && (
          <FieldError>{message}</FieldError>
        )}
        <div className="mt-2 flex justify-end gap-3">
          <ActionButton
            variant="ghost"
            onClick={onClose}
            disabled={saving}
            className="w-fit"
          >
            Cancel
          </ActionButton>
          <ActionButton type="submit" disabled={saving} className="w-fit">
            {saving ? "Saving..." : "Save"}
          </ActionButton>
        </div>
      </form>
    </Modal>
  );
};

export default TrackEditDialog;
