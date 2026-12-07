package ng.verifier.app

import android.content.Context
import ng.verifier.engine.ProviderRules
import ng.verifier.engine.RuleParser
import ng.verifier.engine.RuleSet

/** Reads every *.rules file in assets/rules. The debug build adds a demo file; the release build does not. */
object RulesLoader {

    fun load(context: Context): RuleSet {
        val assets = context.assets
        val names = (assets.list("rules") ?: emptyArray()).filter { it.endsWith(".rules") }.sorted()
        val providers = ArrayList<ProviderRules>()
        val versions = ArrayList<String>()
        var date = ""
        for (name in names) {
            val text = assets.open("rules/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val rules = RuleParser.parse(text)
            providers.addAll(rules.providers)
            versions.add(rules.version)
            if (rules.date > date) date = rules.date
        }
        val version = if (versions.isEmpty()) "none" else versions.joinToString("+")
        return RuleSet(version, if (date.isEmpty()) "undated" else date, providers)
    }
}
