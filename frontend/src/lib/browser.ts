/**
 * Navigation pleine page (CAS, déconnexion ENT). Regroupée dans un objet pour pouvoir l'espionner en test :
 * jsdom n'implémente pas `location.assign`.
 */
export const browser = {
  assign(url: string): void {
    window.location.assign(url)
  },
}
