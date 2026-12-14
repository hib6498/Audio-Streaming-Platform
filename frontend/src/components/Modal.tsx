import { useEffect, useId, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";

interface ModalProps {
  title: string;
  onClose: () => void;
  children: ReactNode;
}

/**
 * A native <dialog> opened with showModal(): the browser traps focus inside,
 * Escape closes it, the page behind is inert, and focus returns to the button
 * that opened it. Clicking the dimmed backdrop also closes it.
 */
const Modal: React.FC<ModalProps> = ({ title, onClose, children }) => {
  const ref = useRef<HTMLDialogElement>(null);
  const titleId = useId();

  useEffect(() => {
    const dialog = ref.current;
    if (dialog && !dialog.open) dialog.showModal();
  }, []);

  return createPortal(
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      onClose={onClose}
      onClick={(e) => {
        if (e.target === e.currentTarget) onClose();
      }}
      className="m-auto bg-black text-white border border-white/40 rounded-lg w-[min(92vw,32rem)] backdrop:bg-black/70"
    >
      <div className="p-6">
        <h2 id={titleId} className="text-xl font-bold mb-4">
          {title}
        </h2>
        {children}
      </div>
    </dialog>,
    document.body,
  );
};

export default Modal;
