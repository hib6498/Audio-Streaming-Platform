import { useState } from "react";
import { messageFor } from "@/api/errors";
import ActionButton from "./ActionButton";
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
      <p>{message}</p>
      {error && (
        <p role="alert" className="text-red-400 mt-3">
          {error}
        </p>
      )}
      <div className="flex gap-3 justify-end mt-6">
        <ActionButton
          type="button"
          onClick={onClose}
          disabled={pending}
          className="w-fit px-6 text-base bg-transparent text-white"
        >
          Cancel
        </ActionButton>
        <ActionButton
          type="button"
          onClick={() => void confirm()}
          disabled={pending}
          className="w-fit px-6 text-base bg-red-400 border-red-400 text-black hover:bg-transparent hover:text-red-400"
        >
          {pending ? "Working..." : confirmLabel}
        </ActionButton>
      </div>
    </Modal>
  );
};

export default ConfirmDialog;
