# Manga / Manhwa Free OCR + Hinglish JSON Bot

**Zero Gemini Key! Zero Paid API!**
Uses **free offline Tesseract OCR** right on GitHub Actions' server.

## How It Works (Simple 2-Way Flow)

1. **Chapter `.ZIP` bhejo Telegram pe** → Bot GitHub ke server pe free Tesseract OCR chalata hai → tumhe **`ocr.json`** + ready copy-paste **Hinglish AI Prompt** bhejta hai.
2. **`ocr.json` ko kisi bhi AI (ChatGPT, Gemini web, Claude) pe daal ke Hinglish translate karo**, aur woh **`.JSON` wapas Telegram pe bhejo** → Bot original `ocr.json` me English ki jagah Hinglish replace karta hai (exact same page numbers, text IDs, reading order!), rules check karta hai (`UPPERCASE`, Roman Hindi, `TUM/TUMHE/TUMHARE` only — never `TU/TUJHE/TERE`), aur clean final **`translated.json`** wapas bhejta hai!

---

## Sirf 1 Secret Setup (3 Minutes!)

1. **Token lo:** Telegram me **`@BotFather`** → `/newbot` → Token copy karo.
2. **Private GitHub Repo:** `https://github.com/new` → naam `mangadub-bot` → **Private** → saari files upload karo (agar `.github` upload na ho, to `Add file -> Create new file` me exact path `.github/workflows/bot.yml` likhkar paste kar do).
3. **Permission & 1 Secret:**
   - **Settings → Actions → General → Workflow permissions** → **Read and write permissions** → **Save**.
   - **Settings → Secrets and variables → Actions → New repository secret**:
     - Name: `TELEGRAM_BOT_TOKEN`
     - Value: tumhara `@BotFather` token
4. **Actions → Manga Hinglish Telegram Bot → Run workflow** dabao.
5. Telegram pe `/start` bhejo, phir koi bhi `.ZIP` bhejo!

## Commands
- `/start` — Intro & instructions
- `/prompt` — Copy-paste Hinglish dubbing prompt for ANY AI
- `/help` — Workflow & limits
- `/status` — Saved OCR chapters & offset status

## Good to Know
- **ZIP limit:** Telegram Bot API max **20 MB**.
- **OCR note:** Tesseract runs free on GitHub's CPU — best results clear English manga/manhwa fonts par milte hain. Stylized SFX ya tilted text kabhi miss ho sakta hai.
- **Accepted translated JSON formats:** Full `pages/items` schema, flat `items` list, ya simple `{"p001_001": "HINGLISH TEXT"}` map — bot sab samajhkar safely original `ocr.json` me English text replace kar deta hai!
