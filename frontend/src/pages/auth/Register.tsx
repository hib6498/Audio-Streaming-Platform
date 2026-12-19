import { useState, type FormEvent } from "react";
import { useNavigate } from "react-router-dom";
import { fieldErrors, getProblem, messageFor } from "@/api/errors";
import { registerUser } from "@/services/authService";
import Link from "@/components/Link";
import LabelInput from "@/components/LabelInput";
import ActionButton from "@/components/ActionButton";
import AuthShell from "@/components/AuthShell";
import FieldError from "@/components/FieldError";

type Errors = Partial<
  Record<
    "username" | "displayName" | "email" | "password" | "confirmPassword",
    string
  >
>;

const Register: React.FC = () => {
  const navigate = useNavigate();
  const [isPending, setIsPending] = useState(false);
  const [errors, setErrors] = useState<Errors>({});
  const [message, setMessage] = useState<string | null>(null);

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);
    const password = String(form.get("password") ?? "");

    setMessage(null);
    if (password !== String(form.get("confirm-password") ?? "")) {
      setErrors({ confirmPassword: "Passwords do not match." });
      return;
    }
    setErrors({});

    setIsPending(true);
    try {
      await registerUser({
        username: String(form.get("username") ?? ""),
        displayName: String(form.get("display-name") ?? "").trim(),
        email: String(form.get("email") ?? "").trim(),
        password,
      });
      navigate("/login");
    } catch (error) {
      const { code } = getProblem(error);
      if (code === "USERNAME_TAKEN") {
        setErrors({ username: messageFor(error) });
      } else if (code === "EMAIL_TAKEN") {
        setErrors({ email: messageFor(error) });
      } else if (code === "VALIDATION_FAILED") {
        const fields = fieldErrors(error);
        setErrors({
          username: fields.username,
          displayName: fields.displayName,
          email: fields.email,
          password: fields.password,
        });
        setMessage(messageFor(error));
      } else {
        setMessage(messageFor(error, "Could not create the account."));
      }
    } finally {
      setIsPending(false);
    }
  };

  return (
    <AuthShell
      title="Create your account"
      subtitle="Share your music and follow the artists you love."
      footer={
        <>
          Already have an account? <Link url="/login">Log in</Link>
        </>
      }
    >
      <form onSubmit={onSubmit} className="mt-6 flex flex-col gap-4">
        <LabelInput
          name="username"
          label="Username"
          error={errors.username}
          inputProps={{
            required: true,
            minLength: 3,
            maxLength: 30,
            pattern: "[A-Za-z0-9_.\\-]+",
            title: "3 to 30 letters, digits, underscore, dot or dash",
            autoComplete: "username",
          }}
        />
        <LabelInput
          name="display-name"
          label="Display name"
          error={errors.displayName}
          inputProps={{ required: true, maxLength: 50, autoComplete: "name" }}
        />
        <LabelInput
          name="email"
          label="Email"
          error={errors.email}
          inputProps={{
            type: "email",
            required: true,
            maxLength: 255,
            autoComplete: "email",
          }}
        />
        <LabelInput
          name="password"
          label="Password"
          error={errors.password}
          inputProps={{
            type: "password",
            required: true,
            minLength: 8,
            maxLength: 128,
            autoComplete: "new-password",
          }}
        />
        <LabelInput
          name="confirm-password"
          label="Confirm password"
          error={errors.confirmPassword}
          inputProps={{
            type: "password",
            required: true,
            autoComplete: "new-password",
          }}
        />
        {message && <FieldError>{message}</FieldError>}
        <ActionButton type="submit" disabled={isPending} className="mt-2">
          {isPending ? "Creating account..." : "Create account"}
        </ActionButton>
      </form>
    </AuthShell>
  );
};

export default Register;
