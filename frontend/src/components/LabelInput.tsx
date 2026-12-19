import { useId, type InputHTMLAttributes, type JSX } from "react";
import Input from "./Input";
import FieldError from "./FieldError";

interface LabelInputProps {
  name: string;
  label: string;
  /** Error text for this field. Shown under the input and linked with aria-describedby. */
  error?: string;
  inputProps?: InputHTMLAttributes<HTMLInputElement>;
}

const LabelInput = ({
  name,
  label,
  error,
  inputProps,
}: LabelInputProps): JSX.Element => {
  const id = useId();
  const errorId = `${id}-error`;

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-semibold text-fg-muted">
        {label}
      </label>
      <Input
        id={id}
        name={name}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        {...inputProps}
      />
      {error && <FieldError id={errorId}>{error}</FieldError>}
    </div>
  );
};

export default LabelInput;
