import { useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import useAuth from "@/hooks/useAuth";
import { messageFor } from "@/api/errors";
import { updateDescription } from "@/services/profileService";
import ActionButton from "./ActionButton";
import LabelTextArea from "./LabelTextArea";
import Modal from "./Modal";

const MAX_LENGTH = 500;

/** The owner's "About" text with an Edit button. `PATCH /users/me` */
const DescriptionEditor: React.FC<{ description: string | null }> = ({
  description,
}) => {
  const { setUser } = useAuth();
  const queryClient = useQueryClient();
  const [open, setOpen] = useState(false);
  const [text, setText] = useState(description ?? "");
  const [message, setMessage] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);

  const openDialog = () => {
    setText(description ?? "");
    setMessage(null);
    setOpen(true);
  };

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setSaving(true);
    setMessage(null);
    try {
      const updated = await updateDescription(text.trim() || null);
      setUser(updated);
      await queryClient.invalidateQueries({ queryKey: ["artist"] });
      setOpen(false);
    } catch (error) {
      setMessage(messageFor(error, "Could not save your description."));
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      <button
        type="button"
        onClick={openDialog}
        className="bg-gray-950 px-3 w-fit underline underline-offset-4 cursor-pointer hover:opacity-80 focus-visible:outline-2 focus-visible:outline-accent"
      >
        {description ? "Edit description" : "Add a description"}
      </button>
      {open && (
        <Modal title="Edit description" onClose={() => setOpen(false)}>
          <form onSubmit={onSubmit} className="flex flex-col gap-3">
            <LabelTextArea
              name="description"
              label="About you"
              maxLength={MAX_LENGTH}
              value={text}
              onChange={setText}
            />
            {message && (
              <p role="alert" className="text-red-400">
                {message}
              </p>
            )}
            <div className="flex gap-3 justify-end mt-2">
              <ActionButton
                type="button"
                onClick={() => setOpen(false)}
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
      )}
    </>
  );
};

export default DescriptionEditor;
