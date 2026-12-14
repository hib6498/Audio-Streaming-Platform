import { useId, type TextareaHTMLAttributes } from "react";

interface LabelTextAreaProps {
  name: string;
  label: string;
  error?: string;
  /** Shown as "12/500" under the field when set. */
  maxLength?: number;
  value: string;
  onChange: (value: string) => void;
  textAreaProps?: TextareaHTMLAttributes<HTMLTextAreaElement>;
}

const LabelTextArea: React.FC<LabelTextAreaProps> = ({
  name,
  label,
  error,
  maxLength,
  value,
  onChange,
  textAreaProps,
}) => {
  const id = useId();
  const errorId = `${id}-error`;

  return (
    <div>
      <label htmlFor={id} className="block text-md font-semibold">
        {label}
      </label>
      <textarea
        id={id}
        name={name}
        rows={4}
        value={value}
        maxLength={maxLength}
        onChange={(e) => onChange(e.currentTarget.value)}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        className="border rounded-md p-2 my-0.5 w-full border-white/50 not-focus:hover:border-white duration-200"
        {...textAreaProps}
      />
      {maxLength !== undefined && (
        <p className="text-xs text-white/70 text-right">
          {value.length}/{maxLength}
        </p>
      )}
      {error && (
        <p id={errorId} role="alert" className="text-sm text-red-400">
          {error}
        </p>
      )}
    </div>
  );
};

export default LabelTextArea;
