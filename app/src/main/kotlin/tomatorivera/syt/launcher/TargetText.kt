package tomatorivera.syt.launcher

import android.content.res.Resources
import tomatorivera.syt.launcher.rules.DomainError
import tomatorivera.syt.launcher.rules.Target

/** What the lists show for [target]: the app's name when known (else its package), or the domain marked as a site. */
fun Resources.targetText(target: Target, appLabels: Map<String, String>): String =
    when (target) {
        is Target.App -> appLabels[target.packageName] ?: target.packageName
        is Target.Domain -> getString(R.string.target_site, target.name)
    }

/** The message for a text that is not a domain. */
fun Resources.domainErrorText(error: DomainError): String =
    getString(
        when (error) {
            DomainError.Blank -> R.string.domain_error_blank
            DomainError.InvalidCharacters -> R.string.domain_error_invalid_characters
            DomainError.NotAFullDomain -> R.string.domain_error_not_a_full_domain
        },
    )

/** How the log names a target: the package of an app, or the domain marked as a site. */
val Target.logName: String
    get() = when (this) {
        is Target.App -> packageName
        is Target.Domain -> "site $name"
    }
