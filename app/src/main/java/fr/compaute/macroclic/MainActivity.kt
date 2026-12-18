package fr.compaute.macroclic

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView
    private val fields = mutableMapOf<String, EditText>()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
        }

        root.addView(TextView(this).apply {
            text = "MacroClic"; textSize = 28f; setTextColor(Color.rgb(255, 107, 53))
        })

        status = TextView(this).apply { textSize = 15f; setPadding(0, dp(8), 0, dp(8)) }
        root.addView(status)

        root.addView(Button(this).apply {
            text = "1. Activer le service d'accessibilité"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        root.addView(TextView(this).apply {
            textSize = 13f
            setPadding(0, dp(4), 0, dp(16))
            text = "Si l'option est grisée (Android 13+) : Paramètres > Applis > MacroClic > ⋮ en haut à droite > " +
                    "« Autoriser les paramètres restreints », puis réessaie."
        })

        fun field(key: String, label: String, value: Int) {
            root.addView(TextView(this).apply { text = label; textSize = 14f; setPadding(0, dp(8), 0, 0) })
            val e = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(value.toString())
            }
            fields[key] = e
            root.addView(e)
        }
        field("delay", "Délai entre deux actions (ms)", prefs.delayMs)
        field("repeat", "Nombre de tours (0 = infini)", prefs.repeat)
        field("jitterMs", "Variation aléatoire du délai ± (ms)", prefs.jitterMs)
        field("jitterPx", "Variation aléatoire de la position ± (px)", prefs.jitterPx)
        field("tap", "Durée d'un appui (ms, 600+ = appui long)", prefs.tapMs)
        field("swipe", "Durée d'un glissé (ms)", prefs.swipeMs)

        root.addView(Button(this).apply {
            text = "2. Enregistrer et afficher le panneau"
            setOnClickListener { saveAndShow() }
        })

        root.addView(TextView(this).apply {
            textSize = 13f
            gravity = Gravity.START
            setPadding(0, dp(16), 0, 0)
            text = "Panneau flottant :\n" +
                    "⠿ déplacer le panneau\n" +
                    "▶ / ■ lancer / arrêter la macro\n" +
                    "＋ ajouter un appui (cible orange)\n" +
                    "↗ ajouter un glissé (vert = départ, rouge = arrivée)\n" +
                    "− retirer la dernière action\n" +
                    "👁 masquer / afficher les cibles\n" +
                    "✕ fermer le panneau\n\n" +
                    "Les cibles se déplacent au doigt et sont jouées dans l'ordre des numéros. " +
                    "La macro est mémorisée. Volume bas = arrêt d'urgence pendant la lecture."
        })

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        status.text = if (ClickService.instance != null) "✅ Service actif" else "⚠️ Service désactivé"
    }

    private fun num(key: String, def: Int, minV: Int) =
        (fields[key]?.text?.toString()?.toIntOrNull() ?: def).coerceAtLeast(minV)

    private fun saveAndShow() {
        val p = Prefs(this)
        p.delayMs = num("delay", 500, 10)
        p.repeat = num("repeat", 0, 0)
        p.jitterMs = num("jitterMs", 0, 0)
        p.jitterPx = num("jitterPx", 0, 0)
        p.tapMs = num("tap", 50, 1)
        p.swipeMs = num("swipe", 300, 1)

        val svc = ClickService.instance
        if (svc == null) {
            Toast.makeText(this, "Active d'abord le service d'accessibilité", Toast.LENGTH_LONG).show()
            return
        }
        svc.showPanel()
        moveTaskToBack(true)
    }
}
