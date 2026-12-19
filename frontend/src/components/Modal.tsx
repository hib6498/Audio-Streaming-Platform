import { useEffect, useId, useRef, type ReactNode } from "react";
import { createPortal } from "react-dom";
import CloseButton from "./CloseButton";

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
      className="m-auto w-[min(92vw,30rem)] max-h-[90dvh] overflow-y-auto rounded-2xl border border-line bg-panel text-fg shadow-pop backdrop:bg-canvas/80 backdrop:backdrop-blur-sm"
    >
      <div className="p-5 sm:p-6">
        <div className="mb-4 flex items-start justify-between gap-4">
          <h2 id={titleId} className="font-display text-xl font-bold">
            {title}
          </h2>
          <CloseButton onClick={onClose} className="-mr-2 -mt-1.5" />
        </div>
        {children}
      </div>
    </dialog>,
    document.body,
  );
};

export default Modal;
