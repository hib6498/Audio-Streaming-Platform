import { useState, type FormEvent } from "react";
import useAuth from "@/hooks/useAuth";
import { loginUser } from "@/services/authService";
import { messageFor } from "@/api/errors";
import LabelInput from "@/components/LabelInput";
import Link from "@/components/Link";
import AuthShell from "@/components/AuthShell";
import FieldError from "@/components/FieldError";
import ActionButton from "@/components/ActionButton";

const Login: React.FC = () => {
  const { login } = useAuth();
  const [isPending, setIsPending] = useState(false);
  const [message, setMessage] = useState<string | null>(null);

  const onSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const form = new FormData(event.currentTarget);

    setIsPending(true);
    setMessage(null);
    try {
      const { accessToken } = await loginUser({
        username: String(form.get("username") ?? ""),
        password: String(form.get("password") ?? ""),
      });
      await login(accessToken, "/");
    } catch (error) {
      setMessage(messageFor(error, "Could not log in. Please try again."));
    } finally {
      setIsPending(false);
    }
  };

  return (
    <AuthShell
      title="Welcome back"
      subtitle="Log in to upload tracks and build playlists."
      footer={
        <>
          New to Ripple? <Link url="/register">Create an account</Link>
        </>
      }
    >
      <form onSubmit={onSubmit} className="mt-6 flex flex-col gap-4">
        <LabelInput
          name="username"
          label="Username or email"
          inputProps={{ required: true, autoComplete: "username" }}
        />
        <LabelInput
          name="password"
          label="Password"
          inputProps={{
            type: "password",
            required: true,
            autoComplete: "current-password",
          }}
        />
        {message && <FieldError>{message}</FieldError>}
        <ActionButton type="submit" disabled={isPending} className="mt-2">
          {isPending ? "Logging in..." : "Log in"}
        </ActionButton>
      </form>
    </AuthShell>
  );
};

export default Login;
