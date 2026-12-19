import type { ReactNode } from "react";
import CloseButton from "./CloseButton";

interface LayoverProps {
  children?: ReactNode;
  closeCallback: () => void;
}

/** Full-screen dimmed layer for focused tasks such as cropping a photo. */
const Layover: React.FC<LayoverProps> = ({ children, closeCallback }) => {
  return (
    <div
      className="fixed inset-0 z-50 flex flex-col overflow-y-auto bg-canvas/90 backdrop-blur-md"
      role="dialog"
      aria-modal="true"
      aria-label="Edit photo"
      onKeyDown={(e) => {
        if (e.key === "Escape") closeCallback();
      }}
    >
      <div className="flex justify-end p-3 sm:p-6">
        <CloseButton
          onClick={closeCallback}
          className="size-11 border border-line-strong bg-panel"
        />
      </div>
      <div className="flex flex-1 items-start justify-center px-3 pb-8 sm:items-center">
        {children}
      </div>
    </div>
  );
};

export default Layover;
