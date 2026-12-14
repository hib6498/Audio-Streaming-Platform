import { useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import type { Playlist } from "@/api/types";
import { fieldErrors, messageFor } from "@/api/errors";
import { updatePlaylist } from "@/services/playlistService";
import ActionButton from "./ActionButton";
import LabelInput from "./LabelInput";
import LabelTextArea from "./LabelTextArea";
import Modal from "./Modal";

const MAX_LENGTH = 255;

interface PlaylistEditDialogProps {
  playlist: Playlist;
  onClose: () => void;
}

/** `PATCH /playlists/{id}`: title and description (a blank description clears it). */
const PlaylistEditDialog: React.FC<PlaylistEditDialogProps> = ({
  playlist,
  onClose,
}) => {
  const queryClient = useQueryClient();
  const [description, setDescription] = useState(playlist.description ?? "");
  const [errors, setErrors] = useState<{ title?: string; description?: string }>({});
  const [message, setMessage] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const title = String(new FormData(event.currentTarget).get("title") ?? "").trim();
    if (!title) {
      setErrors({ title: "Enter a title." });
      return;
    }
    setErrors({});
    setSaving(true);
    setMessage(null);
    try {
      await updatePlaylist(playlist.playlistId, {
        title,
        description: description.trim() || null,
      });
      await Promise.all(
        ["playlist", "playlists", "playlists-of-user", "my-playlists"].map((key) =>
          queryClient.invalidateQueries({ queryKey: [key] }),
        ),
      );
      onClose();
    } catch (error) {
      const fields = fieldErrors(error);
      setErrors({ title: fields.title, description: fields.description });
      setMessage(messageFor(error, "Could not save the playlist."));
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal title="Edit playlist" onClose={onClose}>
      <form onSubmit={onSubmit} noValidate className="flex flex-col gap-3">
        <LabelInput
          name="title"
          label="Title"
          error={errors.title}
          inputProps={{ value: playlist.title, maxLength: MAX_LENGTH, required: true }}
        />
        <LabelTextArea
          name="description"
          label="Description"
          maxLength={MAX_LENGTH}
          value={description}
          onChange={setDescription}
          error={errors.description}
        />
        {message && (
          <p role="alert" className="text-red-400">
            {message}
          </p>
        )}
        <div className="flex gap-3 justify-end mt-2">
          <ActionButton
            type="button"
            onClick={onClose}
            disabled={saving}
            className="w-fit px-6 text-base bg-transparent text-white"
          >
            Cancel
          </ActionButton>
          <ActionButton type="submit" disabled={saving} className="w-fit px-6 text-base">
            {saving ? "Saving..." : "Save"}
          </ActionButton>
        </div>
      </form>
    </Modal>
  );
};

export default PlaylistEditDialog;
