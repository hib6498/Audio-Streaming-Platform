import { useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { cn } from "@sglara/cn";
import ActionButton from "@/components/ActionButton";
import FieldError from "@/components/FieldError";
import Icon from "@/components/Icon";
import { AUDIO_TYPES, checkAudioFile } from "@/utils/uploadRules";

interface FileDragAndDropProps {
  /** Called with a file that passed the contract's type and size checks. */
  onFileSelected: (file: File) => void;
}

const FileDragAndDrop: React.FC<FileDragAndDropProps> = ({ onFileSelected }) => {
  const [isDragging, setIsDragging] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const accept = (file: File | undefined) => {
    if (!file) return;
    const problem = checkAudioFile(file);
    setError(problem);
    if (!problem) onFileSelected(file);
  };

  const handleDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setIsDragging(false);
    accept(e.dataTransfer.files[0]);
  };

  const onInputChange = (e: ChangeEvent<HTMLInputElement>) => {
    accept(e.currentTarget.files?.[0]);
    e.currentTarget.value = "";
  };

  return (
    <div className="mt-6">
      <div
        onDragOver={(e) => e.preventDefault()}
        onDrop={handleDrop}
        onDragEnter={() => setIsDragging(true)}
        onDragLeave={() => setIsDragging(false)}
        className={cn(
          "flex flex-col items-center gap-5 rounded-3xl border-2 border-dashed border-line-strong bg-panel px-4 py-14 text-center transition-colors duration-200",
          isDragging && "border-accent bg-accent-soft",
        )}
      >
        <span className="flex size-16 items-center justify-center rounded-full bg-accent-soft text-accent">
          <Icon name="upload" className="size-8" />
        </span>
        <div>
          <p className="font-display text-xl font-bold">
            Drag and drop an audio file
          </p>
          <p className="mt-1 text-fg-muted">or pick one from your device</p>
        </div>
        <ActionButton
          onClick={() => inputRef.current?.click()}
          className="w-fit"
        >
          Choose file
        </ActionButton>
        <input
          ref={inputRef}
          type="file"
          name="upload"
          accept={AUDIO_TYPES.join(",")}
          aria-label="Audio file"
          onChange={onInputChange}
          hidden
        />
      </div>
      {error && <FieldError className="mt-3">{error}</FieldError>}
    </div>
  );
};

export default FileDragAndDrop;
