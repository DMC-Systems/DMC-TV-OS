package de.dmc.common

/** Weg der Fernbedienung zur sichtbaren DMC-App. Die Berechtigung erhalten nur Apps mit dem DMC-Signaturschluessel. */
object RemoteKeys {
    const val ACTION = "de.dmc.action.REMOTE_KEY"
    const val PERMISSION = "de.dmc.permission.REMOTE"
    const val HANDLED = 1
}
