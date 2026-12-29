package tomatorivera.syt.launcher

import android.app.role.RoleManager
import android.content.Context

/** Whether this app is the one Android opens with the home button. */
fun isHomeScreen(context: Context): Boolean =
    context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
