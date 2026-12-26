import type { Metadata } from "next";
import { Atkinson_Hyperlegible, Jersey_10 } from "next/font/google";
import type { ReactNode } from "react";
import { textures } from "@/lib/textures";
import "./globals.css";

const pixel = Jersey_10({ subsets: ["latin"], weight: "400", variable: "--font-pixel" });
const text = Atkinson_Hyperlegible({ subsets: ["latin"], weight: ["400", "700"], variable: "--font-text" });

export const metadata: Metadata = {
  title: "Self-Host Worlds: mod de Minecraft para jogar com amigos sem servidor",
  description:
    "Mod Fabric que guarda o mundo do grupo no Google Drive. Quem clicar em Jogar primeiro hospeda, e os outros entram no jogo dessa pessoa.",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="pt-BR" className={`${pixel.variable} ${text.variable}`} style={textures}>
      <body>{children}</body>
    </html>
  );
}
