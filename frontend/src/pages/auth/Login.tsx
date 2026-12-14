import { useState, type FormEvent } from "react";
import useAuth from "@/hooks/useAuth";
import { loginUser } from "@/services/authService";
import { messageFor } from "@/api/errors";
import LabelInput from "@/components/LabelInput";
import Link from "@/components/Link";
import BrandMark from "@/components/BrandMark";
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
    <div className="flex flex-col w-full min-h-full items-center mt-15 content-center px-4">
      <BrandMark
        className="flex-col mb-6"
        iconClassName="size-24"
        textClassName="text-3xl"
      />
      <h1 className="text-5xl mx-auto text-center font-bold">Login</h1>
      <form
        onSubmit={onSubmit}
        className="flex flex-col my-8 max-w-84 mx-auto w-full gap-4"
      >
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
        {message && (
          <p role="alert" className="text-red-400">
            {message}
          </p>
        )}
        <ActionButton type="submit" disabled={isPending}>
          {isPending ? "Logging in..." : "Continue"}
        </ActionButton>
      </form>
      <p className="text-center">
        Don't have an account? <Link url="/register">Register</Link>
      </p>
    </div>
  );
};

export default Login;
