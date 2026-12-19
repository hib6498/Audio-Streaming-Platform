import { useState } from "react";
import { messageFor } from "@/api/errors";
import ActionButton from "./ActionButton";
import FieldError from "./FieldError";
import Modal from "./Modal";

interface ConfirmDialogProps {
  title: string;
  message: string;
  confirmLabel: string;
  onConfirm: () => Promise<void>;
  onClose: () => void;
}

const ConfirmDialog: React.FC<ConfirmDialogProps> = ({
  title,
  message,
  confirmLabel,
  onConfirm,
  onClose,
}) => {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const confirm = async () => {
    setPending(true);
    setError(null);
    try {
      await onConfirm();
      onClose();
    } catch (e) {
      setError(messageFor(e, "That did not work. Please try again."));
      setPending(false);
    }
  };

  return (
    <Modal title={title} onClose={onClose}>
      <p className="text-fg-muted">{message}</p>
      {error && <FieldError className="mt-3">{error}</FieldError>}
      <div className="mt-6 flex justify-end gap-3">
        <ActionButton
          variant="ghost"
          onClick={onClose}
          disabled={pending}
          className="w-fit"
        >
          Cancel
        </ActionButton>
        <ActionButton
          variant="danger"
          onClick={() => void confirm()}
          disabled={pending}
          className="w-fit"
        >
          {pending ? "Working..." : confirmLabel}
        </ActionButton>
      </div>
    </Modal>
  );
};

export default ConfirmDialog;
