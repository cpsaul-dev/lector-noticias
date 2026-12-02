package dev.cpsaul.noticias.ai

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Issue #1: cada tarea que la app declara a Núcleo IA en [NewsAiRules.appRules]
 * debe tener plantilla vacía y ejemplo relleno en `assets/ai-templates/`,
 * porque Núcleo hace el benchmark de tokens con esas plantillas al emparejar.
 */
class AiTemplatesCatalogTest {

    private val dir = File("src/main/assets/ai-templates")
    private val empty = JSONObject(File(dir, "templates_empty.json").readText())
    private val examples = JSONObject(File(dir, "templates_examples.json").readText())

    private val validTiers = setOf("task-simple", "task-complex")

    private val declaredTasks: List<String> = appRulesTaskList().map { it.task }

    private fun appRulesTaskList(): List<dev.cpsaul.conectoria.TaskRule> {
        val rulesObj = NewsAiRules.appRules()
        val method = rulesObj.javaClass.methods.first { it.name == "getTasks" || it.name == "getRules" }
        @Suppress("UNCHECKED_CAST")
        return method.invoke(rulesObj) as List<dev.cpsaul.conectoria.TaskRule>
    }

    @Test
    fun everyDeclaredTaskHasEmptyTemplate() {
        val templates = empty.getJSONObject("templates")
        val missing = declaredTasks.filterNot { templates.has(it) }
        assertTrue("Faltan plantillas vacías para: $missing", missing.isEmpty())
        declaredTasks.forEach { task ->
            val t = templates.getJSONObject(task)
            assertTrue("$task: falta system", t.optString("system").isNotBlank())
            assertTrue("$task: falta user", t.optString("user").isNotBlank())
            assertTrue("$task: tier no válido", t.optString("tier") in validTiers)
        }
    }

    @Test
    fun everyDeclaredTaskHasFilledExample() {
        val ex = examples.getJSONObject("examples")
        val missing = declaredTasks.filterNot { ex.has(it) }
        assertTrue("Faltan ejemplos rellenos para: $missing", missing.isEmpty())
        declaredTasks.forEach { task ->
            val e = ex.getJSONObject(task)
            val filled = e.optString("prompt_filled")
            assertTrue("$task: prompt_filled vacío", filled.isNotBlank())
            assertTrue("$task: prompt_filled conserva placeholders", !filled.contains("\${"))
        }
    }

    /** El tier de cada plantilla sale del AiOption que la app declara: LOCAL -> task-simple, COMPLEX -> task-complex. */
    @Test
    fun templateTierMatchesDeclaredOption() {
        val templates = empty.getJSONObject("templates")
        appRulesTaskList().forEach { rule ->
            val option = rule.javaClass.methods.first { it.name == "getOption" }.invoke(rule).toString()
            val expected = when (option) {
                "LOCAL" -> "task-simple"
                "COMPLEX" -> "task-complex"
                else -> error("AiOption sin tier asignado: $option")
            }
            assertEquals("${rule.task}: tier frente a AiOption.$option", expected, templates.getJSONObject(rule.task).getString("tier"))
        }
    }

    @Test
    fun templatesOnlyCoverDeclaredTasks() {
        val declared = appRulesTaskList().map { it.task }.toSet()
        val extra = empty.getJSONObject("templates").keyList().filterNot { it in declared } +
            examples.getJSONObject("examples").keyList().filterNot { it in declared }
        assertTrue("Plantillas sin tarea declarada: $extra", extra.isEmpty())
    }

    @Test
    fun tierMappingMatchesTemplateTiers() {
        val templates = empty.getJSONObject("templates")
        val mapping = empty.getJSONObject("tier_mapping")
        val mapped = mutableMapOf<String, String>()
        mapping.keyList().forEach { tier ->
            assertTrue("tier_mapping: tier no válido $tier", tier in validTiers)
            val arr = mapping.getJSONArray(tier)
            for (i in 0 until arr.length()) mapped[arr.getString(i)] = tier
        }
        val expected = templates.keyList().associateWith { templates.getJSONObject(it).getString("tier") }
        assertEquals(expected, mapped.toMap())
        val ex = examples.getJSONObject("examples")
        ex.keyList().forEach { task ->
            assertEquals("$task: tier del ejemplo", expected[task], ex.getJSONObject(task).getString("tier"))
        }
    }
}

/** `keySet()` no existe en el `org.json` de Android con el que compila el test. */
private fun JSONObject.keyList(): List<String> = keys().asSequence().toList()
