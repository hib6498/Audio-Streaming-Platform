import { useId, type InputHTMLAttributes, type JSX } from "react";
import Input from "./Input";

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
    <div>
      <label htmlFor={id} className="block text-md font-semibold">
        {label}
      </label>
      <Input
        id={id}
        name={name}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        {...inputProps}
      />
      {error && (
        <p id={errorId} role="alert" className="text-sm text-red-400">
          {error}
        </p>
      )}
    </div>
  );
};

export default LabelInput;
