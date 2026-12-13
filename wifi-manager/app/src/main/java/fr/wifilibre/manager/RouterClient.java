package fr.wifilibre.manager;

import java.io.IOException;
import java.util.List;

/**
 * Accès au routeur. Une implémentation par modèle de routeur.
 * Les appels réseau doivent être faits hors du thread principal.
 */
public interface RouterClient {

    /** Liste les appareils connus du routeur (connectés ou non). */
    List<Device> listDevices() throws IOException;

    /** Bloque ou débloque l'accès Internet d'un appareil, identifié par son adresse MAC. */
    void setBlocked(String mac, boolean blocked) throws IOException;

    /** Nom du routeur ou du mode, affiché dans l'app. */
    String name();
}
