import { useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { cn } from "@sglara/cn";
import ActionButton from "@/components/ActionButton";
import uploadImg from "@/assets/upload.svg";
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
    <div>
      <div
        onDragOver={(e) => e.preventDefault()}
        onDrop={handleDrop}
        onDragEnter={() => setIsDragging(true)}
        onDragLeave={() => setIsDragging(false)}
        className={cn(
          "border-dashed border-2 border-white/30 rounded-xl my-4 flex flex-col items-center py-10 px-4 duration-200",
          isDragging && "border-white opacity-50",
        )}
      >
        <span className="invert-100">
          <img src={uploadImg} alt="" />
        </span>
        <p className="font-bold my-8 text-center">
          Drag and drop an audio file to get started
        </p>
        <ActionButton
          type="button"
          onClick={() => inputRef.current?.click()}
          className="w-fit px-4 text-md"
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
      {error && (
        <p role="alert" className="text-red-400">
          {error}
        </p>
      )}
    </div>
  );
};

export default FileDragAndDrop;
