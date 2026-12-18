# JARVIS AI (MVP)

Kotlin + Jetpack Compose Android app: Gemini + ChatGPT router, voice (STT/TTS), phone commands, Room memory.

## Phone se APK banana (bina computer)
1. Is folder ko GitHub repo mein push karo (Termux se).
2. GitHub > repo > Actions > "Build APK" > latest run.
3. Neeche Artifacts se `jarvis-debug-apk` download karo, unzip karo, `app-debug.apk` install karo.
4. App > Settings tab mein Gemini / OpenAI API key daalo.

## Voice commands
- "WhatsApp kholo", "BGMI chalao", "YouTube kholo"
- "Mummy ko call lagao" (confirm poochhegi)
- "Rahul ko message bhejo ki main aa raha hoon" / "Rahul ko whatsapp message bhejo ki ..."
- "Volume 50 percent karo", "flashlight on karo", "battery kitni hai"
- "subah 6 baje alarm laga do", "30 minute ka gaming timer"
- "yaad rakhna ki mujhe chai pasand hai"

## Abhi included nahi (honest list)
- Wake word ("Hey JARVIS" background mein), foreground service
- Notification reading, Accessibility Service
- Backend proxy (keys abhi phone mein encrypted hain, production ke liye proxy banao)
- Image understanding, media playback controls
