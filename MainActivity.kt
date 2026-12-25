package com.example.nfctool

import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.MifareClassic
import android.nfc.tech.MifareUltralight
import android.nfc.tech.NfcA
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Genel amaçlı NFC okuma/yazma uygulaması.
 *
 * Bu uygulama bir etiketi/kartı okur, okunabilen (şifresiz veya varsayılan
 * anahtarlı) verileri gösterir ve kaydeder. Yazma işlevi yalnızca BOŞ /
 * YAZILABİLİR etiketlere, az önce okunan veriyi geri yazar. Kilitli,
 * şifreli veya UID korumalı kartları "klonlamaz"; yalnızca okunabilen
 * verilerle çalışır (NFC Tools benzeri uygulamaların yaptığı gibi).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var nfcAdapter: NfcAdapter
    private lateinit var statusText: TextView
    private lateinit var resultText: TextView
    private lateinit var prefs: SharedPreferences

    private var lastUid: String? = null
    private var lastTechList: List<String> = emptyList()
    private var lastBlocks: MutableMap<Int, String> = mutableMapOf() // sector-block -> hex
    private var lastTagTypeDescription: String = ""

    // Yaygın, kamuya açık varsayılan MIFARE Classic anahtarları.
    // Sadece FABRİKA AYARI / değiştirilmemiş sektörleri okuyabilir;
    // gerçek anahtarla korunan sektörler okunamaz.
    private val knownKeys = listOf(
        byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()),
        byteArrayOf(0xA0.toByte(), 0xA1.toByte(), 0xA2.toByte(), 0xA3.toByte(), 0xA4.toByte(), 0xA5.toByte()),
        byteArrayOf(0xD3.toByte(), 0xF7.toByte(), 0xD3.toByte(), 0xF7.toByte(), 0xD3.toByte(), 0xF7.toByte()),
        byteArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        resultText = findViewById(R.id.resultText)
        prefs = getSharedPreferences("nfc_tool_data", MODE_PRIVATE)

        nfcAdapter = NfcAdapter.getDefaultAdapter(this)
            ?: run {
                statusText.text = "Bu cihazda NFC bulunamadı."
                return
            }

        findViewById<Button>(R.id.saveButton).setOnClickListener { saveCurrentData() }
        findViewById<Button>(R.id.writeButton).setOnClickListener { prepareWriteMode() }

        loadSavedSummary()
    }

    override fun onResume() {
        super.onResume()
        if (!::nfcAdapter.isInitialized) return

        val intent = Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pendingIntentFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            PendingIntent.FLAG_MUTABLE else 0
        val pendingIntent = PendingIntent.getActivity(this, 0, intent, pendingIntentFlags)
        nfcAdapter.enableForegroundDispatch(this, pendingIntent, null, null)
    }

    override fun onPause() {
        super.onPause()
        if (::nfcAdapter.isInitialized) {
            nfcAdapter.disableForegroundDispatch(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val tag: Tag? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)
        }
        if (tag != null) {
            if (writeModeArmed) {
                writeToTag(tag)
            } else {
                readTag(tag)
            }
        }
    }

    // ---------- OKUMA ----------

    private fun readTag(tag: Tag) {
        lastBlocks.clear()
        val uidBytes = tag.id
        lastUid = uidBytes.joinToString("") { String.format("%02X", it) }
        lastTechList = tag.techList.toList()

        val sb = StringBuilder()
        sb.append("UID: ").append(lastUid).append("\n")
        sb.append("Teknolojiler:\n")
        lastTechList.forEach { sb.append("  - ").append(it.substringAfterLast('.')).append("\n") }

        val mifare = MifareClassic.get(tag)
        if (mifare != null) {
            lastTagTypeDescription = "MIFARE Classic (${mifare.size} byte, ${mifare.sectorCount} sektör)"
            sb.append("\nTür: ").append(lastTagTypeDescription).append("\n")
            sb.append(readMifareClassic(mifare))
        } else {
            val ultralight = MifareUltralight.get(tag)
            if (ultralight != null) {
                lastTagTypeDescription = "MIFARE Ultralight / NTAG"
                sb.append("\nTür: ").append(lastTagTypeDescription).append("\n")
                sb.append(readUltralight(ultralight))
            } else {
                lastTagTypeDescription = "Bilinmeyen / desteklenmeyen tür"
                sb.append("\nBu kart tipi (örn. şifreli DESFire) bu genel yöntemle okunamıyor.\n")
                sb.append("Sadece UID bilgisi elde edilebildi.\n")
            }
        }

        resultText.text = sb.toString()
        statusText.text = "Okundu — aşağıda sonuçlar"
    }

    private fun readMifareClassic(mifare: MifareClassic): String {
        val sb = StringBuilder()
        try {
            mifare.connect()
            var readableSectors = 0
            for (sectorIndex in 0 until mifare.sectorCount) {
                var authed = false
                for (key in knownKeys) {
                    if (mifare.authenticateSectorWithKeyA(sectorIndex, key)) {
                        authed = true
                        break
                    }
                }
                if (!authed) {
                    sb.append("Sektör $sectorIndex: kilitli (bilinmeyen anahtar) — atlandı\n")
                    continue
                }
                readableSectors++
                val firstBlock = mifare.sectorToBlock(sectorIndex)
                val blockCount = mifare.getBlockCountInSector(sectorIndex)
                for (b in 0 until blockCount) {
                    val blockIndex = firstBlock + b
                    val data = mifare.readBlock(blockIndex)
                    val hex = data.joinToString(" ") { String.format("%02X", it) }
                    lastBlocks[blockIndex] = hex
                    sb.append("  Blok $blockIndex: $hex\n")
                }
            }
            sb.append("\nOkunabilen sektör sayısı: $readableSectors / ${mifare.sectorCount}\n")
            if (readableSectors < mifare.sectorCount) {
                sb.append("Not: kilitli sektörler genellikle sistemin kendi anahtarıyla korunur ve bu yöntemle okunamaz.\n")
            }
        } catch (e: Exception) {
            sb.append("Okuma hatası: ${e.message}\n")
        } finally {
            try { mifare.close() } catch (_: Exception) {}
        }
        return sb.toString()
    }

    private fun readUltralight(ultralight: MifareUltralight): String {
        val sb = StringBuilder()
        try {
            ultralight.connect()
            var page = 0
            while (page < 64) { // çoğu NTAG/Ultralight bu aralıkta
                try {
                    val data = ultralight.readPages(page)
                    for (i in 0 until 4) {
                        val blockIndex = page + i
                        val pageBytes = data.copyOfRange(i * 4, i * 4 + 4)
                        val hex = pageBytes.joinToString(" ") { String.format("%02X", it) }
                        lastBlocks[blockIndex] = hex
                        sb.append("  Sayfa $blockIndex: $hex\n")
                    }
                    page += 4
                } catch (e: Exception) {
                    break // kart sonu veya erişim hatası
                }
            }
        } catch (e: Exception) {
            sb.append("Okuma hatası: ${e.message}\n")
        } finally {
            try { ultralight.close() } catch (_: Exception) {}
        }
        return sb.toString()
    }

    // ---------- KAYDETME ----------

    private fun saveCurrentData() {
        if (lastUid == null || lastBlocks.isEmpty()) {
            Toast.makeText(this, "Önce bir kart okutun", Toast.LENGTH_SHORT).show()
            return
        }
        val json = JSONObject()
        json.put("uid", lastUid)
        json.put("type", lastTagTypeDescription)
        val blocksArray = JSONArray()
        for ((index, hex) in lastBlocks.toSortedMap()) {
            val entry = JSONObject()
            entry.put("block", index)
            entry.put("data", hex)
            blocksArray.put(entry)
        }
        json.put("blocks", blocksArray)

        prefs.edit().putString("saved_dump", json.toString()).apply()
        Toast.makeText(this, "Veri kaydedildi (UID: $lastUid)", Toast.LENGTH_SHORT).show()
        loadSavedSummary()
    }

    private fun loadSavedSummary() {
        val saved = prefs.getString("saved_dump", null) ?: return
        try {
            val json = JSONObject(saved)
            statusText.text = "Kayıtlı veri: UID ${json.getString("uid")} (${json.getString("type")})"
        } catch (_: Exception) {
        }
    }

    // ---------- YAZMA ----------

    private var writeModeArmed = false

    private fun prepareWriteMode() {
        val saved = prefs.getString("saved_dump", null)
        if (saved == null) {
            Toast.makeText(this, "Yazılacak kayıtlı veri yok, önce okuyup kaydedin", Toast.LENGTH_SHORT).show()
            return
        }
        writeModeArmed = true
        statusText.text = "Şimdi BOŞ/yazılabilir bir etiketi telefona yaklaştırın..."
    }

    private fun writeToTag(tag: Tag) {
        writeModeArmed = false
        val saved = prefs.getString("saved_dump", null) ?: return
        val json = JSONObject(saved)
        val blocksArray = json.getJSONArray("blocks")

        val mifare = MifareClassic.get(tag)
        if (mifare == null) {
            Toast.makeText(this, "Bu etiket MIFARE Classic değil, bu yöntemle yazılamıyor", Toast.LENGTH_LONG).show()
            return
        }

        var writtenBlocks = 0
        try {
            mifare.connect()
            for (i in 0 until blocksArray.length()) {
                val entry = blocksArray.getJSONObject(i)
                val blockIndex = entry.getInt("block")
                val hex = entry.getString("data")
                // Manufacturer/trailer bloklarını (sektörün son bloğu) atla,
                // onlar genellikle anahtar/erişim bitleri içerir ve yazılırsa
                // kartı kilitleyebilir.
                val sectorIndex = mifare.blockToSector(blockIndex)
                val trailerBlock = mifare.sectorToBlock(sectorIndex) + mifare.getBlockCountInSector(sectorIndex) - 1
                if (blockIndex == 0 || blockIndex == trailerBlock) continue

                var authed = false
                for (key in knownKeys) {
                    if (mifare.authenticateSectorWithKeyA(sectorIndex, key)) {
                        authed = true
                        break
                    }
                }
                if (!authed) continue

                val bytes = hex.split(" ").map { it.toInt(16).toByte() }.toByteArray()
                try {
                    mifare.writeBlock(blockIndex, bytes)
                    writtenBlocks++
                } catch (_: Exception) {
                    // bu blok yazılamadı, devam et
                }
            }
            statusText.text = "Yazma tamam: $writtenBlocks blok yazıldı. UID kartın kendi donanım kimliğidir, değiştirilemez (özel 'magic' kart hariç)."
        } catch (e: Exception) {
            Toast.makeText(this, "Yazma hatası: ${e.message}", Toast.LENGTH_LONG).show()
        } finally {
            try { mifare.close() } catch (_: Exception) {}
        }
    }
}
