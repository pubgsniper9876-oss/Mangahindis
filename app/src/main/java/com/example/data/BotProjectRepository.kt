package com.example.data

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.model.BotConfigDraft
import com.example.model.BotFile
import com.example.model.FileCategory
import com.example.model.SecretSpec
import com.example.model.SetupStep
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BotProjectRepository(private val context: Context) {

    private data class BundledSpec(
        val assetPath: String,
        val displayPath: String,
        val summary: String,
        val category: FileCategory,
    )

    private val specs = listOf(
        BundledSpec(
            assetPath = "telegram_bot/bot.py",
            displayPath = "bot.py",
            summary = "2-way bot: ZIP -> Tesseract ocr.json + prompt, and JSON -> Hinglish replace",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/ocr_engine.py",
            displayPath = "ocr_engine.py",
            summary = "Free offline Tesseract OCR with bubble grouping & webtoon strip tiling",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/batch_processor.py",
            displayPath = "batch_processor.py",
            summary = "Safe ZIP extract, batched OCR & resume checkpoints (no API key)",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/json_validator.py",
            displayPath = "json_validator.py",
            summary = "English->Hinglish JSON replacer + UPPERCASE/Roman/TUM rule validator",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/config.py",
            displayPath = "config.py",
            summary = "Minimal config — only TELEGRAM_BOT_TOKEN required",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/telegram_client.py",
            displayPath = "telegram_client.py",
            summary = "Telegram Bot API client with 429 Retry-After & token redaction",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/state_store.py",
            displayPath = "state_store.py",
            summary = "Atomic offset persistence, OCR chapter storage & dedup keys",
            category = FileCategory.CORE,
        ),
        BundledSpec(
            assetPath = "telegram_bot/github/workflows/bot.yml",
            displayPath = ".github/workflows/bot.yml",
            summary = "Installs free tesseract-ocr on Ubuntu & runs bot with 1 secret",
            category = FileCategory.CONFIG,
        ),
        BundledSpec(
            assetPath = "telegram_bot/requirements.txt",
            displayPath = "requirements.txt",
            summary = "Lightweight deps: requests, Pillow, pytesseract, python-dotenv",
            category = FileCategory.CONFIG,
        ),
        BundledSpec(
            assetPath = "telegram_bot/env.example",
            displayPath = ".env.example",
            summary = "Config example — zero AI API key needed",
            category = FileCategory.CONFIG,
        ),
        BundledSpec(
            assetPath = "telegram_bot/gitignore.txt",
            displayPath = ".gitignore",
            summary = "Protects .env & temp work dirs while keeping state/ tracked",
            category = FileCategory.CONFIG,
        ),
        BundledSpec(
            assetPath = "telegram_bot/state/gitkeep.txt",
            displayPath = "state/.gitkeep",
            summary = "Tracks persistent offsets & saved ocr.json chapters",
            category = FileCategory.CONFIG,
        ),
        BundledSpec(
            assetPath = "telegram_bot/tests/test_validation.py",
            displayPath = "tests/test_validation.py",
            summary = "10 unit tests: bubble grouping, JSON merge, rules, Zip-Slip & state",
            category = FileCategory.TESTS,
        ),
        BundledSpec(
            assetPath = "telegram_bot/README.md",
            displayPath = "README.md",
            summary = "Simple 1-secret setup guide & 2-way Telegram workflow",
            category = FileCategory.DOCS,
        ),
    )

    fun loadAllFiles(): List<BotFile> {
        return specs.map { spec ->
            val raw = readAssetText(spec.assetPath)
            val lines = if (raw.isEmpty()) 0 else raw.count { it == '\n' } + 1
            val bytes = raw.toByteArray(StandardCharsets.UTF_8).size
            BotFile(
                displayPath = spec.displayPath,
                assetPath = spec.assetPath,
                summary = spec.summary,
                category = spec.category,
                content = raw,
                lineCount = lines,
                sizeBytes = bytes,
            )
        }
    }

    private fun readAssetText(path: String): String {
        return context.assets.open(path).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }

    fun generateCustomEnvExample(draft: BotConfigDraft): String {
        return buildString {
            appendLine("# Free Tesseract OCR + Hinglish JSON Replacer Bot (NO GEMINI KEY!)")
            appendLine("TELEGRAM_BOT_TOKEN=YOUR_TELEGRAM_BOT_TOKEN_FROM_BOTFATHER")
            appendLine("ALLOWED_CHAT_IDS=")
            appendLine("OCR_LANG=eng")
            appendLine("OCR_PSM=11")
            appendLine("OCR_MIN_CONFIDENCE=45")
            appendLine("OCR_BATCH_SIZE=${draft.ocrBatchSize}")
            appendLine("AUTO_UPPERCASE_ON_MERGE=true")
        }
    }

    fun exportProjectZip(files: List<BotFile>, draft: BotConfigDraft): Uri {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val zipFile = File(exportDir, "mangadub-free-ocr-bot.zip")
        ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
            for (file in files) {
                val content = if (file.displayPath == ".env.example") {
                    generateCustomEnvExample(draft)
                } else {
                    file.content
                }
                val entry = ZipEntry(file.displayPath)
                zos.putNextEntry(entry)
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            zipFile,
        )
    }

    fun exportSingleFile(file: BotFile, draft: BotConfigDraft): Uri {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = file.displayPath.replace('/', '_').removePrefix(".")
        val outFile = File(exportDir, safeName.ifBlank { "bot_file.txt" })
        val content = if (file.displayPath == ".env.example") {
            generateCustomEnvExample(draft)
        } else {
            file.content
        }
        outFile.writeText(content, StandardCharsets.UTF_8)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile,
        )
    }

    fun getRequiredSecrets(): List<SecretSpec> = listOf(
        SecretSpec(
            name = "TELEGRAM_BOT_TOKEN",
            required = true,
            description = "Sirf yahi EK secret chahiye! Telegram me @BotFather ko /newbot bhejkar token lo.",
            example = "123456789:AAH...",
        ),
    )

    fun getAndroidSetupSteps(): List<SetupStep> = listOf(
        SetupStep(
            id = "get_tg_token",
            stepNumber = 1,
            title = "Sirf Telegram Token Lo (1 min)",
            subtitle = "Koi Gemini key ya Google AI Studio nahi chahiye!",
            instructions = listOf(
                "Telegram me @BotFather kholo -> /newbot bhejo.",
                "Bot ka naam aur username choose karo.",
                "Jo token mile use copy kar lo.",
            ),
            tip = "Free offline Tesseract OCR direct GitHub ke server par chalega.",
            actionCopyLabel = "Copy /newbot",
            actionCopyValue = "/newbot",
        ),
        SetupStep(
            id = "upload_github",
            stepNumber = 2,
            title = "1-Tap Auto Upload (Zero Manual Upload!)",
            subtitle = "Home screen se app khud repo bana ke saari files daal dega",
            instructions = listOf(
                "Home screen par '1. GitHub Token Banao' dabao -> Generate token -> copy karo.",
                "Token paste karo (repo naam mangadub-bot already bhara hai).",
                "'3. Upload All 14 Files Automatically' dabao — .github/workflows/bot.yml samet sab upload ho jayega!",
            ),
            tip = "Upload hone ke baad tum token delete kar sakte ho — hum save nahi karte.",
            externalUrl = "https://github.com/settings/tokens/new?scopes=repo,workflow&description=MangaDubBot",
        ),
        SetupStep(
            id = "one_secret_run",
            stepNumber = 3,
            title = "1 Secret Dalo & Run Karo (1 min)",
            subtitle = "ZIP bhejo -> ocr.json lo -> AI se translate -> wapas bhejo!",
            instructions = listOf(
                "Repo Settings -> Actions -> General -> 'Read and write permissions' -> Save.",
                "Settings -> Secrets and variables -> Actions -> sirf 1 secret add karo: TELEGRAM_BOT_TOKEN.",
                "Actions -> 'Manga Hinglish Telegram Bot' -> 'Run workflow' dabao.",
                "Telegram pe chapter .ZIP bhejo -> bot ocr.json + AI prompt bhejega. Translate karke .JSON wapas bhejo -> English ki jagah Hinglish replace hokar milega!",
            ),
            tip = "Prompt kabhi bhi dobara chahiye to Telegram me /prompt bhejo.",
            actionCopyLabel = "Copy /prompt",
            actionCopyValue = "/prompt",
        ),
    )

    companion object {
        const val SAMPLE_VALID_JSON = """{
  "chapter_id": "solo_ch001",
  "source_zip": "chapter_01.zip",
  "total_pages": 2,
  "pages": [
    {
      "page_number": 1,
      "image_file": "001.png",
      "items": [
        {
          "id": "p001_001",
          "type": "dialogue",
          "text": "KYA TUMHE LAGTA HAI TUM MUJHE HARA SAKTE HO?",
          "reading_order": 1
        },
        {
          "id": "p001_002",
          "type": "sfx",
          "text": "DHAMAAM!",
          "reading_order": 2
        }
      ]
    },
    {
      "page_number": 2,
      "image_file": "002.png",
      "items": [
        {
          "id": "p002_001",
          "type": "narration",
          "text": "BINA KISI WARNING KE DUNGEON GATE KHUL GAYA.",
          "reading_order": 1
        }
      ]
    }
  ]
}"""

        const val SAMPLE_BROKEN_JSON = """{
  "chapter_id": "solo_ch001",
  "source_zip": "chapter_01.zip",
  "total_pages": 2,
  "pages": [
    {
      "page_number": 1,
      "image_file": "001.png",
      "items": [
        {
          "id": "p001_001",
          "type": "dialogue",
          "text": "Tu yahan kya kar raha hai? Tujhe dar nahi lagta?",
          "reading_order": 1
        },
        {
          "id": "p001_002",
          "type": "dialogue",
          "text": "YOU SHOULD NEVER HAVE COME TO THIS PLACE WITH YOUR FRIENDS!",
          "reading_order": 2
        },
        {
          "id": "p001_003",
          "type": "narration",
          "text": "अरे यह क्या हो गया!",
          "reading_order": 3
        }
      ]
    }
  ]
}"""
    }
}
