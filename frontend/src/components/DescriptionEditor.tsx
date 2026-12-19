import { useState, type FormEvent } from "react";
import { useQueryClient } from "@tanstack/react-query";
import useAuth from "@/hooks/useAuth";
import { messageFor } from "@/api/errors";
import { updateDescription } from "@/services/profileService";
import ActionButton from "./ActionButton";
import LabelTextArea from "./LabelTextArea";
import Modal from "./Modal";
import FieldError from "./FieldError";
import Icon from "./Icon";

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
      <ActionButton
        variant="secondary"
        onClick={openDialog}
        className="min-h-10 w-fit px-4 text-sm"
      >
        <Icon name="edit" className="size-4" />
        {description ? "Edit description" : "Add a description"}
      </ActionButton>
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
            {message && <FieldError>{message}</FieldError>}
            <div className="flex gap-3 justify-end mt-2">
              <ActionButton
                variant="ghost"
                onClick={() => setOpen(false)}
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
      )}
    </>
  );
};

export default DescriptionEditor;
