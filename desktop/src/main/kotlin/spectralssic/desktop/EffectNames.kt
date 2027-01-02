package spectralssic.desktop

import echo.music.dsp.core.effects.SoundEffect

val SoundEffect.label: String
  get() =
    when (this) {
      SoundEffect.NONE -> "Normal"
      SoundEffect.UNDERWATER -> "Bajo el agua"
      SoundEffect.NEXT_ROOM -> "Otra habitación"
      SoundEffect.CONCERT -> "Concierto"
      SoundEffect.AROUND -> "Audio 8D"
      SoundEffect.RADIO -> "Radio antigua"
      SoundEffect.VINYL -> "Vinilo"
    }

val SoundEffect.description: String
  get() =
    when (this) {
      SoundEffect.NONE -> "La canción tal como es"
      SoundEffect.UNDERWATER -> "Apagado y con vaivén"
      SoundEffect.NEXT_ROOM -> "Detrás de una pared"
      SoundEffect.CONCERT -> "Eco de sala grande"
      SoundEffect.AROUND -> "Gira a tu alrededor, con auriculares"
      SoundEffect.RADIO -> "Metálico y con ruido"
      SoundEffect.VINYL -> "Cálido y con chasquidos"
    }
