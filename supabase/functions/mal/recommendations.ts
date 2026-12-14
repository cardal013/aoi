// Sugestões do MAL para "What to read next": quem gostou deste manga também gostou de...
import type { SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2"
import { HttpError } from "../_shared/http.ts"
import { callMalPublicApi } from "./mal_api.ts"

const RECOMMENDATION_LIMIT = 6

type MalRecommendation = {
  node: { id: number; title: string; main_picture?: { medium?: string; large?: string } }
  num_recommendations: number
}

/** mal_id de um manga da biblioteca: o que a app mandou ou a ligação já feita na cloud. */
async function findMalId(service: SupabaseClient, userId: string, body: Record<string, unknown>): Promise<number | null> {
  if (typeof body.mal_id === "number" && body.mal_id > 0) {
    return body.mal_id
  }
  if (typeof body.manga_id !== "string" || body.manga_id === "") {
    return null
  }
  const { data, error } = await service
    .from("user_manga_mal")
    .select("mal_id")
    .eq("user_id", userId)
    .eq("manga_id", body.manga_id)
    .eq("link_state", "LINKED")
    .maybeSingle()
  if (error) {
    throw error
  }
  return data?.mal_id ?? null
}

export async function getMangaRecommendations(service: SupabaseClient, userId: string, body: Record<string, unknown>) {
  const malId = await findMalId(service, userId, body)
  if (malId === null) {
    return { linked: false, recommendations: [] }
  }

  const response = await callMalPublicApi(`/manga/${malId}?fields=recommendations`)
  if (!response.ok) {
    console.error("MAL recusou as sugestões:", response.status, await response.text())
    throw new HttpError(502, "mal_unavailable")
  }
  const manga = await response.json()
  const recommendations = ((manga.recommendations ?? []) as MalRecommendation[])
    .slice(0, RECOMMENDATION_LIMIT)
    .map((item) => ({
      mal_id: item.node.id,
      title: item.node.title,
      cover_url: item.node.main_picture?.large ?? item.node.main_picture?.medium ?? null,
      count: item.num_recommendations,
    }))
  return { linked: true, recommendations: recommendations }
}
