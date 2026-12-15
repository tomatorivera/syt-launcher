package tomatorivera.syt.launcher.rules

/** Everything the engine evaluates. For now only rules; manual blocks and reason prompts join later. */
data class Restrictions(val rules: List<Rule>)
