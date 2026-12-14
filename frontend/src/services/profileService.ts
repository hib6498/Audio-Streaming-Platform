import { authApi } from "@/api/client";
import type { CurrentUser } from "@/api/types";

/** `PUT /users/me/avatar`: multipart, one part named `file`. */
export const updateAvatar = async (file: File): Promise<void> => {
  const body = new FormData();
  body.append("file", file);
  await authApi.put("/users/me/avatar", body);
};

/** `PATCH /users/me`: the description (up to 500 characters); `null` clears it. */
export const updateDescription = async (
  description: string | null,
): Promise<CurrentUser> => {
  const { data } = await authApi.patch<CurrentUser>("/users/me", {
    description,
  });
  return data;
};
