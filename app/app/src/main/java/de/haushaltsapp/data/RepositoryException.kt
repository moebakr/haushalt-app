package de.haushaltsapp.data

/** Fachlicher Fehler aus dem Repository (z. B. ungültiger Einladungscode). Die Meldung wird angezeigt. */
class RepositoryException(message: String, cause: Throwable? = null) : Exception(message, cause)
