import { audioApi, authApi } from "@/api/client";
import type { Page, PublicUser, UserRef } from "@/api/types";

const getArtists = async (page = 0, size = 20): Promise<Page<UserRef>> => {
  const { data } = await audioApi.get<Page<UserRef>>("/artists", {
    params: { page, size },
  });
  return data;
};

const getArtist = async (id: number): Promise<PublicUser> => {
  const { data } = await authApi.get<PublicUser>(`/users/${id}`);
  return data;
};

export { getArtists, getArtist };
