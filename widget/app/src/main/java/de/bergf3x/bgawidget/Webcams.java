/*
 * BGL Wetter & News
 * Copyright (c) 2026 bergf3x. Alle Rechte vorbehalten.
 * Nutzung, Vervielfaeltigung und Weitergabe nur mit ausdruecklicher Erlaubnis des Urhebers.
 */
package de.bergf3x.bgawidget;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Webcams mit festem Standbild: Liste, Abruf, Zwischenspeicher und Aufnahmezeit. */
final class Webcams {
    static final class Cam {
        final String id;
        final String name;
        final String source;
        final String page;
        final String[] urls;
        final boolean small;
        /** Kleines Rasterbild (nur wo die Quelle es anbietet), sonst null: dann dient das grosse Bild. */
        String thumb;
        /** true, wenn page nur eine gemeinsame Seite fuer mehrere Kameras ist (Link nicht kamera-genau). */
        boolean generic;
        /** 360-Grad-Panorama (sehr breites Bild). */
        boolean pano;
        /** Mitte des Vorschau-Ausschnitts im Panorama (Anteil der Bildbreite). */
        float panX = 0.5f;
        /** Hoehe in m (0 = unbekannt) und Beschreibung/Schlagwoerter fuer die Suche (aus der Kameraliste). */
        int elev;
        String desc = "";
        /** Nur Webseite, kein Bild in der App. */
        final boolean link;

        Cam(String id, String name, String source, String page, boolean small, String... urls) {
            this.id = id;
            this.name = name;
            this.source = source;
            this.page = page;
            this.small = small;
            this.urls = urls;
            this.link = urls.length == 0;
        }
    }

    /** Region in der Liste; ids verweisen auf Cam.id. chip = Kurzname fuer den Reiter (null = kein Reiter). */
    static final class Folder {
        final String name;
        final String chip;
        final String[] ids;

        Folder(String name, String chip, String... ids) {
            this.name = name;
            this.chip = chip;
            this.ids = ids;
        }
    }

    private static Cam foto(String slug, String name) {
        String base = "https://www.foto-webcam.eu/webcam/" + slug + "/current/";
        Cam c = new Cam("fw_" + slug, name, "foto-webcam.eu", "https://www.foto-webcam.eu/webcam/" + slug + "/", false,
                base + "1920.jpg", base + "1200.jpg");
        c.thumb = base + "400.jpg";
        return c;
    }

    private static Cam terra(String slug, String name) {
        String base = "https://www.terra-hd.de/" + slug + "/img/current/";
        return new Cam("th_" + slug, name, "terra-hd.de", "https://www.terra-hd.de/" + slug + "/", false,
                base + "1920.jpg", base + "1200.jpg");
    }

    private static Cam feratel(int n, String name) {
        Cam c = new Cam("fe_" + n, name + " (Vorschaubild)", "Feratel", "https://www.berchtesgaden.de/webcams", true,
                "https://wtvthmb.feratel.com/thumbnails/" + n + ".jpeg?t=38&design=v5");
        c.generic = true;
        return c;
    }

    private static Cam panomax(int id, String sub, String name) {
        return new Cam("px_" + id, name, "Panomax", "https://" + sub + ".panomax.com/", false,
                "https://panodata.panomax.com/cams/" + id + "/preview_og.jpg");
    }

    /** Roundshot-Kamera: Kennung aus der Kamera-Seite; Vorschau = /thumbnail, Bild = /medium (je per Weiterleitung). */
    private static Cam roundshot(String host, String slug, int id, String name, float panX) {
        String base = "https://" + host + ".roundshot.com/";
        Cam c = new Cam("rs_" + slug, name, "Roundshot", base + slug + "/", false, base + "cams/" + id + "/medium");
        c.thumb = base + "cams/" + id + "/thumbnail";
        c.pano = panX >= 0;
        c.panX = panX;
        return c;
    }

    /** Panomax-Kamera der Region Cervinia (Seite cervinia.panomax.com/<slug>). */
    private static Cam cervinia(String slug, int id, String name) {
        return new Cam("px_" + id, name, "Panomax", "https://cervinia.panomax.com/" + slug, false,
                "https://panodata.panomax.com/cams/" + id + "/preview_og.jpg");
    }

    /**
     * Kamera ueber den Bild-Host von windy.com (Betreiber der Kamera steht im Namen). Liste: preview (400 px), Einzelansicht: normal (960 px),
     * notfalls das Original. Die Seite ist die meteoblue-Webcam-Uebersicht fuer den Berg bzw. die Gegend (nicht kamera-genau).
     */
    private static final String MB = "https://www.meteoblue.com/de/wetter/webcams/";

    private static Cam windy(long id, String name, String desc, String page) {
        String base = "https://imgproxy.windy.com/_/";
        String tail = "/plain/current/" + id + "/original.jpg?v=2";
        Cam c = new Cam("wy_" + id, name, "windy.com", page, false,
                base + "normal" + tail, base + "full" + tail);
        c.thumb = base + "preview" + tail;
        c.generic = true;
        c.desc = desc;
        return c;
    }

    /** Kamera mit kamera-genauer Seite (kein Hinweis auf eine gemeinsame Seite). */
    private static Cam exact(Cam c) {
        c.generic = false;
        return c;
    }

    private static Cam link(String id, String name, String source, String page) {
        return new Cam("lk_" + id, name, source, page, false);
    }

    private static final Cam[] BASE = {
            foto("jenner-sued", "Jenner Süd"),
            foto("jenner-ost", "Jenner Ost"),
            foto("funtenseetauern", "Funtenseetauern"),
            foto("funtensee", "Kärlingerhaus am Funtensee"),
            foto("stoehrhaus", "Stöhrhaus"),
            foto("stahlhaus", "Carl-von-Stahl-Haus"),
            foto("windbeutelbaron", "Windbeutelbaron"),
            terra("hoegl", "Högl"),
            terra("hintersee", "Hintersee"),
            terra("stoisser-alm", "Stoißer Alm"),
            terra("neue-traunsteiner-huette", "Neue Traunsteiner Hütte"),
            new Cam("ls_koenigssee", "Königssee", "livespotting.com / wetter.com", "https://www.berchtesgaden.de/webcams/webcam-koenigssee", false,
                    "https://wettercom-c1.livespotting.com/memfs/c61cba4f-68a3-488e-b2e4-ffb8e182794f/ee9cf6ad-1e23-47f2-ae2e-91aed7e21352/live/main.jpg"),
            new Cam("px_rossfeld", "Rossfeld Panoramastraße", "Panomax", "https://rossfeld.panomax.com/", true,
                    "https://panodata.panomax.com/cams/1028/preview_og.jpg"),
            feratel(3004, "Jennerbahn"),
            feratel(3009, "Jenneralm"),
            feratel(3005, "Högl"),
            feratel(3006, "Hochschwarzeck Ramsau"),
            feratel(3007, "Lockstein"),
            feratel(3345, "Götschen Talstation"),
            panomax(7, "grossglockner", "Kaiser-Franz-Josefs-Höhe"),
            panomax(16, "fuschertoerl", "Fuschertörl"),
            panomax(17, "edelweissspitze", "Edelweißspitze"),
            foto("freiwandeck", "Freiwandeck – Blick zum Großglockner"),
            foto("wallackhaus", "Wallackhaus Süd"),
            foto("wallackhaus-nord", "Wallackhaus Nord"),
            roundshot("zbag", "rothorn", 1045, "Rothorn", 0.56f),
            roundshot("zbag", "matterhornglacierparadise", 964, "Matterhorn Glacier Paradise", 0.3f),
            roundshot("zbag", "trockener-steg", 1044, "Trockener Steg", 0.17f),
            roundshot("zbag", "hohtaelli", 1043, "Hohtälli", 0.63f),
            roundshot("zbag", "hirli", 1047, "Hirli", 0.14f),
            roundshot("zbag", "sunnegga", 1049, "Sunnegga", -1f),
            roundshot("zbag", "riffelberg", 1048, "Riffelberg", -1f),
            roundshot("zbag", "schwarzsee", 2090, "Schwarzsee", 0.27f),
            roundshot("zermatt", "gornergrat", 1042, "Gornergrat", 0.48f),
            roundshot("zermatt", "monterosa", 1551, "Monte Rosa", 0.4f),
            roundshot("zbag", "blauherd", 2091, "Blauherd", 0.74f),
            cervinia("plateau-rosa", 931, "Plateau Rosa (Cervinia)"),
            cervinia("bec-carre", 1256, "Bec Carré (Cervinia)"),
            cervinia("matterhorn", 867, "Matterhorn (Cervinia)"),
            windy(1583261246L, "Jenner Mittelstation", "Jennerbahn Schönau am Königssee", MB + "watzmann_deutschland_2813594"),
            windy(1598784562L, "Schönau – Hoher Göll, Hohes Brett, Jenner", "Schönau am Königssee Wellnesshotel Zechmeisterlehen Berchtesgaden", MB + "watzmann_deutschland_2813594"),
            windy(1366494908L, "Watzmannhaus – Hocheck", "Watzmannhaus Watzmannfrau Hocheck Aufstieg Berchtesgaden", MB + "watzmann_deutschland_2813594"),
            windy(1366494503L, "Watzmannhaus – Grünstein", "Watzmannhaus Grünstein Hoher Göll Berchtesgaden", MB + "watzmann_deutschland_2813594"),
            windy(1249475916L, "Ramsau Malerwinkl – Kapelle", "Ramsau bei Berchtesgaden Malerwinkl Kapelle", MB + "watzmann_deutschland_2813594"),
            windy(1373532646L, "Ramsau – Watzmann, Steinberg, Hochkalter", "Ramsau bei Berchtesgaden Gästehaus Amort Watzmann Steinberg Hochkalter", MB + "watzmann_deutschland_2813594"),
            windy(1414766053L, "Ramsau Hintersee", "Ramsau bei Berchtesgaden Hintersee Ufer", MB + "watzmann_deutschland_2813594"),
            exact(windy(1250002741L, "Kehlsteinhaus", "Kehlsteinhaus Kehlstein Obersalzberg Berchtesgaden feratel Kamera 3003",
                    "https://webtvfc.feratel.com/webtv/?cam=3003")),
            // Windy-Kameras der Alpen (Namen und Seiten von meteoblue)
            windy(1697038975L, "Fieschertal – Jungfraujoch", "Fieschertal: Jungfraujoch Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1793918049L, "Fieschertal – Lauterbrunnen, Jungfraujoch - Jungfraujoch (1)", "Fieschertal: Lauterbrunnen, Jungfraujoch - Jungfraujoch Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1793918050L, "Fieschertal – Lauterbrunnen, Jungfraujoch - Jungfraujoch (2)", "Fieschertal: Lauterbrunnen, Jungfraujoch - Jungfraujoch Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1697041107L, "Fieschertal – Mönchsjochhütte", "Fieschertal: Mönchsjochhütte Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1621146563L, "Grindelwald – Blick Nordost", "Grindelwald › North-east Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1621749755L, "Grindelwald – Eiger", "Grindelwald › West: Eiger Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1697035243L, "Grindelwald – Eiger Express Panorama Mast 4", "Grindelwald: Eiger Express Panorama Mast 4 Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1739289607L, "Grindelwald – Eigergletscher", "Grindelwald: Eigergletscher Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1697065974L, "Grindelwald – Mittellegihütte", "Grindelwald: Mittellegihütte Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1232543197L, "Lauterbrunnen – Jungfraujoch - Gletscherhorn", "Lauterbrunnen › South-east: Jungfraujoch - Gletscherhorn Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1697040629L, "Lauterbrunnen – Lauberhorn Wixi", "Lauterbrunnen: Lauberhorn Wixi Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1697032276L, "Lauterbrunnen – Ostgrat", "Lauterbrunnen: Ostgrat Eiger Jungfrau", MB + "eiger_schweiz_2660928"),
            windy(1511632060L, "Breuil-Cervinia – Matterhorn", "Breuil-Cervinia: Matterhorn Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1728950020L, "Breuil-Cervinia – Seggiovia Campetto, Cervino/Matterhorn", "Breuil-Cervinia: Seggiovia Campetto, Cervino/Matterhorn Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1742724160L, "Valtournenche – Blick Nordost", "Valtournenche › North-east Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1793916503L, "Valtournenche – Breuil-Cervinia - Seggiovia Campetto, LE GRAND MURAILLES 1", "Valtournenche: Breuil-Cervinia - Seggiovia Campetto, LE GRAND MURAILLES 1 Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1793916794L, "Valtournenche – Breuil-Cervinia - Seggiovia Campetto, LE GRAND MURAILLES 2", "Valtournenche: Breuil-Cervinia - Seggiovia Campetto, LE GRAND MURAILLES 2 Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1674059200L, "Valtournenche – Cervinia", "Valtournenche › West: Cervinia Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1354970874L, "Valtournenche – Cervino Ski Paradise - Testa Grigia - Snowpark Zermatt", "Valtournenche › East: Cervino Ski Paradise - Testa Grigia - Snowpark Zermatt Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1726911338L, "Gosau – Hinterer Gosausee", "Gosau: Hinterer Gosausee Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1675621663L, "Hallstatt – Blick Nordwest (1)", "Hallstatt › North-west Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1697116370L, "Hallstatt – Blick Nordwest (2)", "Hallstatt › North-west Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1675621863L, "Hallstatt – Blick Südwest", "Hallstatt › South-west Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1592497860L, "Obertraun – Dachstein", "Obertraun: Dachstein Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1321553354L, "Ramsau am Dachstein – Rittisberg - Durchat", "Ramsau am Dachstein › North-west: Rittisberg - Durchat Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1601988947L, "Ramsau am Dachstein – Rittisberg Beach", "Ramsau am Dachstein: Rittisberg Beach Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1232544564L, "Schladming – Dachstein Skywalk - Treppe ins Nichts - Dachsteiner Gletscher", "Schladming › North-west: Dachstein Skywalk - Treppe ins Nichts - Dachsteiner Gletscher Dachstein", MB + "dachstein_%C3%B6sterreich_2775701"),
            windy(1702598450L, "Arabba – Marmolada - Pista Fodoma", "Arabba: Marmolada - Pista Fodoma Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1592498036L, "Canazei – Arabba - Porta Vescovo", "Canazei: Arabba - Porta Vescovo Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1520953187L, "Canazei – Colac", "Canazei: Colac Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1520953318L, "Canazei – Funivia Ciampac - Colac - Gran Vernel", "Canazei: Funivia Ciampac - Colac - Gran Vernel Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1521017745L, "Canazei – Marmolada - Fedaia Lake - Passo Fedaia", "Canazei: Marmolada - Fedaia Lake - Passo Fedaia Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1521017198L, "Canazei – Passo Pordoi - Pordoi Pass - Sass Pordoi - Sasso Pordoi - Piz Boè", "Canazei: Passo Pordoi - Pordoi Pass - Sass Pordoi - Sasso Pordoi - Piz Boè Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1793913306L, "Livinallongo del Col di Lana – Arabba, Marmolada - Pista Fodoma (1)", "Livinallongo del Col di Lana: Arabba, Marmolada - Pista Fodoma Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1793913311L, "Livinallongo del Col di Lana – Arabba, Marmolada - Pista Fodoma (2)", "Livinallongo del Col di Lana: Arabba, Marmolada - Pista Fodoma Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1793913315L, "Livinallongo del Col di Lana – Arabba, Marmolada - Pista Fodoma (3)", "Livinallongo del Col di Lana: Arabba, Marmolada - Pista Fodoma Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1592498119L, "Livinallongo del Col di Lana – Pordoi - Pass", "Livinallongo del Col di Lana: Pordoi - Pass Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1708560020L, "Moena – Val di Fassa - Cima Uomo", "Moena: Val di Fassa - Cima Uomo Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1199725954L, "Vigo di Fassa - Vich – Passo Fedaia - Fedaia Lake - Marmolada - Ciampedie - Vigo Di Fassa - Rosengarten Group - Gran Vernel", "Vigo di Fassa - Vich: Passo Fedaia - Fedaia Lake - Marmolada - Ciampedie - Vigo Di Fassa - Rosengarten Group - Gran Vernel Marmolada Marmolata", MB + "marmolata_italien_3173892"),
            windy(1386926077L, "Ceresole Reale – Lago di Ceresole", "Ceresole Reale › North-west: Lago di Ceresole Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1793918800L, "Ceresole Reale – Lago di Ceresole - Levanna", "Ceresole Reale: Lago di Ceresole - Levanna Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1793918801L, "Ceresole Reale – Levanna", "Ceresole Reale › South-east: Levanna Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1511000462L, "Ceresole Reale – Serrù Lake - Alpe Mandetto - Levanna", "Ceresole Reale › South: Serrù Lake - Alpe Mandetto - Levanna Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1200059572L, "Cogne – Prato di Sant’Orso", "Cogne › South: Prato di Sant’Orso Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1701345675L, "Locana – Blick Nordwest", "Locana › North-west Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1758871891L, "Noasca – Blick Nord", "Noasca › North Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1701346055L, "Noasca – Cascata di Noasca", "Noasca › North: Cascata di Noasca Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1415791621L, "Pont Canavese – Rifugio Pontese", "Pont Canavese: Rifugio Pontese Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1597755390L, "Rhemes-Notre-Dame – Rhemes Notre Dame", "Rhemes-Notre-Dame: Rhemes Notre Dame Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1632216627L, "Ronco Canavese – Blick West", "Ronco Canavese › West Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1605686712L, "Valsavarenche – Colle del Nivolet", "Valsavarenche: Colle del Nivolet Gran Paradiso", MB + "gran-paradiso_italien_3175889"),
            windy(1210440892L, "Chamonix-Mont-Blanc – Aiguille du Midi", "Chamonix-Mont-Blanc: Aiguille du Midi Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1296935766L, "Les Bossons – From Aiguille du Midi (3.800 mts) looking to East", "Les Bossons: From Aiguille du Midi (3.800 mts) looking to East Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1227963697L, "Les Bossons – Mont Blanc du Tacul - Mont Blanc", "Les Bossons › South: Mont Blanc du Tacul - Mont Blanc Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1654609248L, "Saint-Gervais-les-Bains – Mont Blanc", "Saint-Gervais-les-Bains › South-east: Mont Blanc Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1584146065L, "Saint-Gervais-les-Bains – Refuge du Goûter(3815m) - Mont Blanc (1)", "Saint-Gervais-les-Bains: Refuge du Goûter(3815m) - Mont Blanc Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1584146142L, "Saint-Gervais-les-Bains – Refuge du Goûter(3815m) - Mont Blanc (2)", "Saint-Gervais-les-Bains: Refuge du Goûter(3815m) - Mont Blanc Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1654609184L, "Saint-Gervais-les-Bains – Tête Rousse Hut", "Saint-Gervais-les-Bains › North: Tête Rousse Hut Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1210440825L, "Courmayeur – Pointe Helbronner (1)", "Courmayeur › North-west: Pointe Helbronner Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1493135755L, "Courmayeur – Pointe Helbronner (2)", "Courmayeur: Pointe Helbronner Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1543536207L, "Courmayeur – Pra Neyron", "Courmayeur: Pra Neyron Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1699919817L, "Courmayeur – Versante Val Veny, Monte Bianco", "Courmayeur: Versante Val Veny, Monte Bianco Mont Blanc Monte Bianco", MB + "mont-blanc_frankreich_3181986"),
            windy(1647505953L, "Alagna Valsesia – Blick Nord", "Alagna Valsesia › North Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1670843917L, "Alagna Valsesia – Blick Südost", "Alagna Valsesia › South-east Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1675293691L, "Gressoney-La-Trinité", "Gressoney-La-Trinité Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1793913252L, "Gressoney-La-Trinité – Gressoney-La-Trinité, Monterosa - Gabiet", "Gressoney-La-Trinité: Gressoney-La-Trinité, Monterosa - Gabiet Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1667865371L, "Gressoney-La-Trinité – Gressoney-La-Trinité, Monterosa - Punta Indren", "Gressoney-La-Trinité: Gressoney-La-Trinité, Monterosa - Punta Indren Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1675726647L, "Macugnaga (1)", "Macugnaga Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1676018482L, "Macugnaga (2)", "Macugnaga Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1411549464L, "Macugnaga – Belvedere Glacier", "Macugnaga › South-west: Belvedere Glacier Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1575096789L, "Macugnaga – Piemonte, Italia: Parete est monte rosa", "Macugnaga: Piemonte, Italia: Parete est monte rosa Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1488290340L, "Macugnaga – Ufficio Informazioni e Accoglienza Turistica (IAT) Macugnaga - Monte Rosa Valle Anzasca - Via Horlovono", "Macugnaga › West: Ufficio Informazioni e Accoglienza Turistica (IAT) Macugnaga - Monte Rosa Valle Anzasca - Via Horlovono Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1350085805L, "Hinterbichl – Bichl - Quirl", "Hinterbichl › West: Bichl - Quirl Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1451337941L, "Kals am Großglockner – Blick nach Westen", "Kals am Großglockner: Blick nach Westen Großglockner", MB + "gro%C3%9Fglockner_%C3%B6sterreich_2777697"),
            windy(1467645786L, "Kals am Großglockner – Kals - Austria", "Kals am Großglockner › South: Kals - Austria Großglockner", MB + "gro%C3%9Fglockner_%C3%B6sterreich_2777697"),
            windy(1793871858L, "Kals am Großglockner – Kalser Glocknerstraße - Glocknerwinkel", "Kals am Großglockner › West: Kalser Glocknerstraße - Glocknerwinkel Großglockner", MB + "gro%C3%9Fglockner_%C3%B6sterreich_2777697"),
            windy(1358436082L, "Kals am Großglockner – Lucknerhütte am Fuße des Großglockners", "Kals am Großglockner: Lucknerhütte am Fuße des Großglockners Großglockner", MB + "gro%C3%9Fglockner_%C3%B6sterreich_2777697"),
            windy(1657860160L, "Prägraten am Großvenediger – Blick Nord", "Prägraten am Großvenediger › North Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1542749127L, "Virgen – Burgruine Rabenstein - Sonnberg", "Virgen › South-west: Burgruine Rabenstein - Sonnberg Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1357563920L, "Bramberg am Wildkogel – Bergbahnen Wildkogel / Bramberg / Smaragdbahn - Tourismusbüro Bramberg / Wildkogel-Arena", "Bramberg am Wildkogel › West: Bergbahnen Wildkogel / Bramberg / Smaragdbahn - Tourismusbüro Bramberg / Wildkogel-Arena Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1793910157L, "Bramberg am Wildkogel – Goßkopf", "Bramberg am Wildkogel: Goßkopf Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1228893778L, "Dienten am Hochkönig – Hotel Übergossene Alm - Hochkoenig", "Dienten am Hochkönig: Hotel Uebergossene Alm - Hochkoenig Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1225044830L, "Dienten am Hochkönig – Übergossene Alm Resort (1)", "Dienten am Hochkönig › North-east: Übergossene Alm Resort Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1228893952L, "Dienten am Hochkönig – Übergossene Alm Resort (2)", "Dienten am Hochkönig › South: Übergossene Alm Resort Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1249044455L, "Kirchdorf – Krimml - WasserWelten", "Kirchdorf: Krimml - WasserWelten Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1793871878L, "Krimml – Krimml Waterfalls", "Krimml › South-east: Krimml Waterfalls Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1343259913L, "Krimml – Krimmler Tauernhaus - Klockerkarkopf - Krimmler Achental", "Krimml › South: Krimmler Tauernhaus - Klockerkarkopf - Krimmler Achental Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1232542968L, "Maria Alm am Steinernen Meer – Maria Alm, Hochkönig - Bergstation Hochmais", "Maria Alm am Steinernen Meer: Maria Alm, Hochkönig - Bergstation Hochmais Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1793916633L, "Mühlbach am Hochkönig – Hochkönig - Kingscab Bergstation (1)", "Mühlbach am Hochkönig: Hochkönig - Kingscab Bergstation Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1793916685L, "Mühlbach am Hochkönig – Hochkönig - Kingscab Bergstation (2)", "Mühlbach am Hochkönig: Hochkönig - Kingscab Bergstation Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1793916687L, "Mühlbach am Hochkönig – Hochkönig - Kingscab Bergstation (3)", "Mühlbach am Hochkönig: Hochkönig - Kingscab Bergstation Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1793916690L, "Mühlbach am Hochkönig – Hochkönig - Kingscab Bergstation (4)", "Mühlbach am Hochkönig: Hochkönig - Kingscab Bergstation Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1418255103L, "Mühlbach am Hochkönig – Kings Cab Bergstation", "Mühlbach am Hochkönig: Kings Cab Bergstation Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1183129527L, "Mühlbach am Hochkönig – Mühlbach Karbachalm Kabinenbahn", "Mühlbach am Hochkönig: Mühlbach Karbachalm Kabinenbahn Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1592497849L, "Mühlbach am Hochkönig – Sonnenhang: Hotel Bergheimat", "Mühlbach am Hochkönig: Sonnenhang: Hotel Bergheimat Hochkönig", MB + "hochk%C3%B6nig_%C3%B6sterreich_2776012"),
            windy(1648485483L, "Neukirchen am Großvenediger – Nationalpark Chalets - Skilift", "Neukirchen am Großvenediger: Nationalpark Chalets - Skilift Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1648485503L, "Neukirchen am Großvenediger – Nationalpark Chalets - Sulzbachtäler", "Neukirchen am Großvenediger: Nationalpark Chalets - Sulzbachtäler Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1511388662L, "Neukirchen am Großvenediger – Wildkogel Arena, Austria", "Neukirchen am Großvenediger: Wildkogel Arena, Austria Großvenediger", MB + "gro%C3%9Fvenediger_%C3%B6sterreich_2777560"),
            windy(1654300332L, "Sexten - Sesto – 3Zinnen Dolomites - Rotwand Bergstation", "Sexten - Sesto: 3Zinnen Dolomites - Rotwand Bergstation Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1793913297L, "Sexten - Sesto – 3Zinnen Dolomites - Signaue, Bergstation Stiergarten", "Sexten - Sesto: 3Zinnen Dolomites - Signaue, Bergstation Stiergarten Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1507248232L, "Sexten - Sesto – 3Zinnen Dolomites - Signaue, Hennstoll - Talstation Signaue & Drei Zinnen", "Sexten - Sesto: 3Zinnen Dolomites - Signaue, Hennstoll - Talstation Signaue & Drei Zinnen Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1572308367L, "Sexten - Sesto – 3Zinnen Dolomites - Talstation Porzen, Rotwand", "Sexten - Sesto: 3Zinnen Dolomites - Talstation Porzen, Rotwand Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1753561631L, "Sexten - Sesto – Caravan Park Sexten", "Sexten - Sesto: Caravan Park Sexten Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1793871792L, "Sexten - Sesto – Family-Resort Rainer", "Sexten - Sesto: Family-Resort Rainer Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1579974914L, "Sexten - Sesto – Moos", "Sexten - Sesto › North-west: Moos Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1575912683L, "Sexten - Sesto – Rotwandwiesen Chalets", "Sexten - Sesto › South-east: Rotwandwiesen Chalets Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1793906310L, "Sexten - Sesto – Valle di Sesto", "Sexten - Sesto › North-west: Valle di Sesto Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1793906308L, "Sexten - Sesto – Zwölferkofel", "Sexten - Sesto › South: Zwölferkofel Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1458381541L, "Toblach - Dobbiaco – Three peaks of Lavaredo", "Toblach - Dobbiaco › South-west: Three peaks of Lavaredo Drei Zinnen Tre Cime", MB + "drei-zinnen_italien_3165272"),
            windy(1448269590L, "Blatten – Hydro Exploitation Zmutt Zermatt", "Blatten › West: Hydro Exploitation Zmutt Zermatt Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1653991636L, "Zermatt – Gornergrat", "Zermatt: Gornergrat Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1449922420L, "Zermatt – Matterhorn Glacier - Matterhorn Glacier Trail", "Zermatt › South: Matterhorn Glacier - Matterhorn Glacier Trail Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1697031023L, "Zermatt – Monte Rosa", "Zermatt: Monte Rosa Monte Rosa", MB + "monte-rosa_italien_2658971"),
            windy(1448269748L, "Zermatt – Mutt chapel", "Zermatt › North-east: Mutt chapel Matterhorn Cervino", MB + "matterhorn_schweiz_2659729"),
            windy(1581838659L, "St. Leonhard im Pitztal", "St. Leonhard im Pitztal Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1703595383L, "St. Leonhard im Pitztal – Sölden - Tiefenbachkogl", "St. Leonhard im Pitztal: Sölden - Tiefenbachkogl Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1602874075L, "Sölden – Blick Süd", "Sölden › South Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1793872035L, "Sölden – Blick auf Vent", "Sölden: Blick auf Vent Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1318259010L, "Sölden – Gaislachkoglbahn Bergstation II - 007 Elements", "Sölden › West: Gaislachkoglbahn Bergstation II - 007 Elements Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1606827309L, "Sölden – Rettenbachferner", "Sölden: Rettenbachferner Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1421246523L, "Sölden – Schwarze Schneid", "Sölden: Schwarze Schneid Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1691499366L, "Sölden – Schwarzkogl Talstation", "Sölden: Schwarzkogl Talstation Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1606827306L, "Sölden – Tiefenbachferner Tal", "Sölden: Tiefenbachferner Tal Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1793872034L, "Sölden – Venter Seibahn", "Sölden: Venter Seibahn Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            windy(1631231356L, "Sölden – Ötztal - Schwarze Schneid Mittelstation", "Sölden: Ötztal - Schwarze Schneid Mittelstation Wildspitze", MB + "wildspitze_%C3%B6sterreich_2761197"),
            // nur Webseite (kein Standbild abrufbar)
            link("avisec_kfjh", "Kaiser-Franz-Josefs-Haus", "avisec", "https://avisec.com/feed/kfjh"),
            link("avisec_glocknerhaus", "Glocknerhaus", "avisec", "https://avisec.com/feed/glocknerhaus"),
            link("jenner_berg", "Jenner Bergstation", "Nur Webseite · bergfex", "https://www.bergfex.com/jenner-schoenau-am-koenigssee/webcams/c23475/"),
            new Cam("lk_obersalzberg", "Obersalzberg – Watzmann im Blick", "blickfix", "https://www.blickfix.com/webcams/webcam-obersalzberg-watzmann-im-blick?type=17023", false,
                    "https://www.blickfix.com/fileadmin/storage01.blickfix.com/BI03CAM01/BI03CAM01-webcam-current-small.jpg"),
            link("hochlenzer", "Hochlenzer – Schönau und Watzmann", "Nur Webseite · bergfex", "https://www.bergfex.com/berchtesgaden-gutshof-obersalzberg/webcams/c2341/"),
            link("nationalpark", "Nationalpark: Jenner, Funtensee, Ramsau", "Nur Webseite · Nationalpark", "https://nationalpark-berchtesgaden.bayern.de/english/service/media/webcam/index.htm"),
            link("dir_schoenau", "Alle Webcams Schönau", "Nur Webseite · bergfex", "https://www.bergfex.com/bayern/langlaufen/schoenau-am-koenigssee/webcams/"),
            link("dir_bgd", "Alle Webcams Berchtesgaden", "Nur Webseite · berchtesgaden.de", "https://www.berchtesgaden.de/webcams"),
    };

    /** Laender in Reiter-Reihenfolge. */
    static final String[] LANDS = {"Deutschland", "Österreich", "Schweiz", "Italien", "Frankreich"};

    /**
     * Bergregionen je Land: {Land, Region, ...}. Eintrag "Name:Teil|Teil" fasst mehrere der Bereiche aus REGIONS
     * zu einer Region zusammen, sonst gilt der Name aus REGIONS.
     */
    private static final String[][] LAND_REGIONS = {
            {"Deutschland", "Berchtesgadener Land:Jenner und Königssee|Berchtesgaden und Obersalzberg|Ramsau und Hintersee|Nationalpark und Hütten|Bad Reichenhall|Webcam-Verzeichnisse",
                    "Chiemgau", "Tegernsee und Voralpen", "Garmisch und Zugspitze", "Allgäu"},
            {"Österreich", "Salzburger Land", "Salzkammergut", "Zillertal", "Nordtirol", "Osttirol", "Vorarlberg", "Kärnten", "Steiermark", "Dachstein", "Ötztal und Pitztal"},
            {"Schweiz", "Zermatt und Matterhorn", "Berner Oberland", "Ostschweiz"},
            {"Italien", "Südtirol", "Cervinia", "Dolomiten", "Monte Rosa", "Gran Paradiso", "Monte Bianco"},
            {"Frankreich", "Mont Blanc"},
    };

    /** Region eines Landes mit allen ihren Kameras (Kennungen in Anzeigereihenfolge). */
    static final class Region {
        final String land;
        final String name;
        final String[] ids;

        Region(String land, String name, String[] ids) {
            this.land = land;
            this.name = name;
            this.ids = ids;
        }
    }

    static volatile Region[] REGS = new Region[0];

    /** Alle Kameras (eingebaute + aus der Kameraliste geladene) und die Regionen daraus. */
    static volatile Cam[] CAMS = BASE;
    /** Kennung -> Platz in CAMS, passend zu CAMS. */
    private static volatile java.util.Map<String, Integer> INDEX = new java.util.HashMap<>();
    static volatile Folder[] FOLDERS = new Folder[0];
    /** true, wenn eine neue Kameraliste geladen wurde, aber noch nicht in die Anzeige uebernommen ist. */
    static volatile boolean dirty;
    private static volatile java.util.Map<String, Cam> EXTRA = new java.util.LinkedHashMap<>();

    /**
     * Regionen in Anzeigereihenfolge: {Name, Reiter (leer = keiner), eingebaute Kameras, Kameras aus der Liste (Kennungen von foto-webcam.eu)}.
     * Zuordnung nach Lage; die Eintraege der Liste stammen aus einer von Hand getroffenen Bergauswahl.
     */
    private static final String[][] REGIONS = {
            {"Jenner und Königssee", "Jenner", "fw_jenner-sued fw_jenner-ost ls_koenigssee fe_3004 fe_3009 fe_3345 wy_1583261246 wy_1598784562 lk_jenner_berg", ""},
            {"Berchtesgaden und Obersalzberg", "Berchtesgaden", "th_hoegl fe_3005 px_rossfeld fw_windbeutelbaron fe_3007 wy_1250002741 lk_obersalzberg lk_hochlenzer", ""},
            {"Ramsau und Hintersee", "Ramsau", "th_hintersee fe_3006 th_stoisser-alm wy_1414766053 wy_1249475916 wy_1373532646", "vorderloiplsau"},
            {"Nationalpark und Hütten", "Nationalpark", "wy_1366494908 wy_1366494503 fw_funtenseetauern fw_funtensee fw_stoehrhaus fw_stahlhaus th_neue-traunsteiner-huette lk_nationalpark", ""},
            {"Bad Reichenhall", "Bad Reichenhall", "", "hochstaufen salzburg"},
            {"Chiemgau", "Chiemgau", "", "wendelstein-ost wendelstein-west hochfelln hochfelln-alpen traunstein-sued traunstein rauschberg hochries-sued hochries-nord hochries hochries-ost kampenwand schleching samerberg"},
            {"Tegernsee und Voralpen", "Tegernsee", "", "buchstein kochelsee wallberg pendling-ost pendling-west tegernseewest bruennsteinhaus"},
            {"Garmisch und Zugspitze", "Zugspitze", "", "bzb-gipfel zugspitze-sued zugspitze zugspitze-nord zugspitze-ost sonnalpin meilerhuette-haus meilerhuette wank kandahar-express kreuzeck eibsee-nord hausberg bzb-tal eibsee-hotel gsteig"},
            {"Allgäu", "Allgäu", "", "nebelhorn fellhorn tegelberg"},
            {"Salzburger Land", "Salzburg", "px_16 px_17 wy_1357563920 wy_1793910157 wy_1228893778 wy_1225044830 wy_1228893952 wy_1249044455 wy_1793871878 wy_1343259913 wy_1232542968 wy_1793916633 wy_1793916685 wy_1793916687 wy_1793916690 wy_1418255103 wy_1183129527 wy_1592497849 wy_1648485483 wy_1648485503 wy_1511388662", "sonnblick kleinfleisskees hochkoenig rauris wasserfallboden rudolfshuette thomaseck obertauern2 mooserboden asitz obertauern1 hundsfeldsee gernkogel sonnblickbasis hackelhuette hackelhuette-nord zellamsee schwaigerhaus passlueg"},
            {"Salzkammergut", "Salzkammergut", "", "gjaidstein simonyhuette hochleckenhaus attersee attersee2"},
            {"Zillertal", "Zillertal", "", "tuxertal tristner gamshuette schlegeis"},
            {"Nordtirol", "Nordtirol", "", "hintereisferner2 hintereisferner1 tisenjoch jamtalferner bockkogel braunschweigerhuette russkopf sulzkogel wannenkogel bremerhuette st-anton innsbruck toelzer-huette trins wilder-kaiser st-johann-in-tirol-west st-johann-in-tirol"},
            {"Osttirol", "Osttirol", "wy_1350085805 wy_1451337941 wy_1467645786 wy_1793871858 wy_1358436082 wy_1657860160 wy_1542749127", "kreuzspitze lucknerhaus glocknerwinkel lienz dolomitenhuette kalsertal virgen-nord"},
            {"Vorarlberg", "Vorarlberg", "", "ruefikopf gargellen-sued gargellen-west diedamskopf koerbersee furkajoch dornbirn"},
            {"Kärnten", "Kärnten", "px_7 fw_freiwandeck fw_wallackhaus fw_wallackhaus-nord lk_avisec_kfjh lk_avisec_glocknerhaus",
                    "adlersruhe oberwalderhuette gletscher-sued ankogel-sued gletscher-nord feldkopf feldkopf-west ankogel-nord hagener-huette polinik liesgelespitz dobratsch falkert-nord ederplan falkert zechneralm turrach-ost turrach-west heidi-chalets lorenzalm schulterkogel"},
            {"Steiermark", "Steiermark", "", "hochkar sarstein krakau hotel-lindenhof grimming"},
            {"Südtirol", "Südtirol", "wy_1654300332 wy_1793913297 wy_1507248232 wy_1572308367 wy_1753561631 wy_1793871792 wy_1579974914 wy_1575912683 wy_1793906310 wy_1793906308 wy_1458381541", "langenferner becherhaus ridnaun weissbrunnferner rieserferner chavalatsch kronplatz rittnerhorn trafoi zallinger dreizinnenblick hochmuth gummer"},
            {"Cervinia", "Cervinia", "px_931 px_1256 px_867 wy_1511632060 wy_1728950020 wy_1742724160 wy_1793916503 wy_1793916794 wy_1674059200 wy_1354970874", ""},
            {"Zermatt und Matterhorn", "Zermatt", "rs_rothorn rs_matterhornglacierparadise rs_trockener-steg rs_hohtaelli rs_hirli rs_sunnegga rs_riffelberg rs_schwarzsee rs_gornergrat rs_monterosa rs_blauherd wy_1448269590 wy_1653991636 wy_1449922420 wy_1697031023 wy_1448269748", ""},
            {"Berner Oberland", "Berner Oberland", "wy_1697038975 wy_1793918049 wy_1793918050 wy_1697041107 wy_1621146563 wy_1621749755 wy_1697035243 wy_1739289607 wy_1697065974 wy_1232543197 wy_1697040629 wy_1697032276", "konkordiahuette glecksteinhuette"},
            {"Ostschweiz", "Ostschweiz", "", "pizol wildhaus hoherkasten hochhamm"},
            // Windy-Regionen (nur Kameras aus der Liste oben)
            {"Dachstein", "Dachstein", "wy_1726911338 wy_1675621663 wy_1697116370 wy_1675621863 wy_1592497860 wy_1321553354 wy_1601988947 wy_1232544564", ""},
            {"Ötztal und Pitztal", "Ötztal und Pitztal", "wy_1581838659 wy_1703595383 wy_1602874075 wy_1793872035 wy_1318259010 wy_1606827309 wy_1421246523 wy_1691499366 wy_1606827306 wy_1793872034 wy_1631231356", ""},
            {"Dolomiten", "Dolomiten", "wy_1702598450 wy_1592498036 wy_1520953187 wy_1520953318 wy_1521017745 wy_1521017198 wy_1793913306 wy_1793913311 wy_1793913315 wy_1592498119 wy_1708560020 wy_1199725954", ""},
            {"Monte Rosa", "Monte Rosa", "wy_1647505953 wy_1670843917 wy_1675293691 wy_1793913252 wy_1667865371 wy_1675726647 wy_1676018482 wy_1411549464 wy_1575096789 wy_1488290340", ""},
            {"Gran Paradiso", "Gran Paradiso", "wy_1386926077 wy_1793918800 wy_1793918801 wy_1511000462 wy_1200059572 wy_1701345675 wy_1758871891 wy_1701346055 wy_1415791621 wy_1597755390 wy_1632216627 wy_1605686712", ""},
            {"Monte Bianco", "Monte Bianco", "wy_1210440825 wy_1493135755 wy_1543536207 wy_1699919817", ""},
            {"Mont Blanc", "Mont Blanc", "wy_1210440892 wy_1296935766 wy_1227963697 wy_1654609248 wy_1584146065 wy_1584146142 wy_1654609184", ""},
            {"Webcam-Verzeichnisse", "", "lk_dir_schoenau lk_dir_bgd", ""},
    };

    /** Berg und seine Kameras; nur fuer die Suche (z. B. "Watzmann" findet auch Kameras mit Blick auf den Berg). */
    static final class Peak {
        final String name;
        final String[] ids;

        Peak(String name, String ids) {
            this.name = name;
            this.ids = words(ids);
        }
    }

    /** Berge und ihre Kameras (Titel und Schlagwoerter bei foto-webcam bzw. angesehene Bilder). Eine Kamera darf in mehreren stehen. */
    static final Peak[] PEAKS = {
            new Peak("Zugspitze", "fw_zugspitze-sued fw_bzb-gipfel fw_zugspitze fw_zugspitze-ost fw_zugspitze-nord fw_sonnalpin fw_meilerhuette fw_meilerhuette-haus fw_wank fw_kandahar-express fw_kreuzeck fw_eibsee-nord fw_hausberg fw_bzb-tal fw_eibsee-hotel fw_gsteig"),
            new Peak("Watzmann", "fw_windbeutelbaron fw_funtenseetauern lk_obersalzberg lk_hochlenzer fw_jenner-sued fw_jenner-ost ls_koenigssee th_hintersee wy_1366494908 wy_1366494503 wy_1249475916 wy_1373532646 wy_1414766053"),
            new Peak("Großglockner", "px_7 px_16 px_17 fw_freiwandeck fw_wallackhaus fw_wallackhaus-nord fw_lucknerhaus fw_glocknerwinkel fw_adlersruhe fw_oberwalderhuette fw_kalsertal lk_avisec_kfjh lk_avisec_glocknerhaus wy_1451337941 wy_1467645786 wy_1793871858 wy_1358436082"),
            new Peak("Matterhorn", "rs_matterhornglacierparadise rs_gornergrat rs_rothorn rs_hohtaelli rs_trockener-steg rs_hirli rs_schwarzsee rs_monterosa rs_blauherd px_867 wy_1511632060 wy_1728950020 wy_1742724160 wy_1793916503 wy_1793916794 wy_1674059200 wy_1354970874 wy_1448269590 wy_1449922420 wy_1448269748"),
            new Peak("Säntis", "fw_hochhamm fw_wildhaus"),
            new Peak("Wendelstein", "fw_wendelstein-west fw_wendelstein-ost"),
            new Peak("Hochkalter", "fw_vorderloiplsau th_hintersee th_stoisser-alm"),
            new Peak("Untersberg", "fw_stoehrhaus"),
            new Peak("Wilder Kaiser", "fw_wilder-kaiser fw_st-johann-in-tirol-west fw_pendling-ost"),
            new Peak("Dachstein", "fw_gjaidstein fw_simonyhuette fw_hotel-lindenhof wy_1726911338 wy_1675621663 wy_1697116370 wy_1675621863 wy_1592497860 wy_1321553354 wy_1601988947 wy_1232544564"),
            new Peak("Hochkönig", "fw_hochkoenig wy_1228893778 wy_1225044830 wy_1228893952 wy_1232542968 wy_1793916633 wy_1793916685 wy_1793916687 wy_1793916690 wy_1418255103 wy_1183129527 wy_1592497849"),
            new Peak("Ortler", "fw_trafoi fw_chavalatsch"),
            new Peak("Mont Blanc", "wy_1210440892 wy_1296935766 wy_1227963697 wy_1654609248 wy_1584146065 wy_1584146142 wy_1654609184 wy_1210440825 wy_1493135755 wy_1543536207 wy_1699919817"),
            new Peak("Monte Rosa", "wy_1647505953 wy_1670843917 wy_1675293691 wy_1793913252 wy_1667865371 wy_1675726647 wy_1676018482 wy_1411549464 wy_1575096789 wy_1488290340 wy_1653991636 wy_1697031023"),
            new Peak("Eiger Jungfrau", "wy_1697038975 wy_1793918049 wy_1793918050 wy_1697041107 wy_1621146563 wy_1621749755 wy_1697035243 wy_1739289607 wy_1697065974 wy_1232543197 wy_1697040629 wy_1697032276"),
            new Peak("Wildspitze", "wy_1581838659 wy_1703595383 wy_1602874075 wy_1793872035 wy_1318259010 wy_1606827309 wy_1421246523 wy_1691499366 wy_1606827306 wy_1793872034 wy_1631231356"),
            new Peak("Drei Zinnen", "wy_1654300332 wy_1793913297 wy_1507248232 wy_1572308367 wy_1753561631 wy_1793871792 wy_1579974914 wy_1575912683 wy_1793906310 wy_1793906308 wy_1458381541"),
            new Peak("Großvenediger", "wy_1350085805 wy_1657860160 wy_1542749127 wy_1357563920 wy_1793910157 wy_1249044455 wy_1793871878 wy_1343259913 wy_1648485483 wy_1648485503 wy_1511388662"),
            new Peak("Marmolada Marmolata", "wy_1702598450 wy_1592498036 wy_1520953187 wy_1520953318 wy_1521017745 wy_1521017198 wy_1793913306 wy_1793913311 wy_1793913315 wy_1592498119 wy_1708560020 wy_1199725954"),
            new Peak("Gran Paradiso", "wy_1386926077 wy_1793918800 wy_1793918801 wy_1511000462 wy_1200059572 wy_1701345675 wy_1758871891 wy_1701346055 wy_1415791621 wy_1597755390 wy_1632216627 wy_1605686712"),
    };

    /** Namen der Berge, in denen die Kamera steht (fuer die Suche). */
    static String peakNames(String camId) {
        StringBuilder sb = new StringBuilder();
        for (Peak p : PEAKS) {
            for (String id : p.ids) {
                if (id.equals(camId)) {
                    sb.append(' ').append(p.name);
                    break;
                }
            }
        }
        return sb.toString();
    }

    static {
        rebuild();
    }

    private static String[] words(String s) {
        return s.trim().isEmpty() ? new String[0] : s.trim().split("\\s+");
    }

    /** CAMS und FOLDERS aus den eingebauten Kameras und der geladenen Kameraliste neu bilden. */
    static synchronized void rebuild() {
        java.util.Map<String, Cam> ex = EXTRA;
        java.util.List<Cam> all = new java.util.ArrayList<>(java.util.Arrays.asList(BASE));
        all.addAll(ex.values());
        Cam[] arr = all.toArray(new Cam[0]);
        java.util.Map<String, Integer> idx = new java.util.HashMap<>();
        for (int i = 0; i < arr.length; i++) idx.put(arr[i].id, i);
        INDEX = idx;
        CAMS = arr;
        java.util.List<Folder> fs = new java.util.ArrayList<>();
        for (String[] r : REGIONS) {
            java.util.List<String> ids = new java.util.ArrayList<>(java.util.Arrays.asList(words(r[2])));
            java.util.List<Cam> ext = new java.util.ArrayList<>();
            for (String slug : words(r[3])) {
                Cam c = ex.get("fw_" + slug);
                if (c != null) ext.add(c);
            }
            java.util.Collections.sort(ext, (a, b) -> Integer.compare(b.elev, a.elev));
            for (Cam c : ext) ids.add(c.id);
            if (r.length > 4) ids.addAll(java.util.Arrays.asList(words(r[4])));
            fs.add(new Folder(r[0], r[1].isEmpty() ? null : r[1], ids.toArray(new String[0])));
        }
        FOLDERS = fs.toArray(new Folder[0]);
        java.util.List<Region> rg = new java.util.ArrayList<>();
        for (String[] l : LAND_REGIONS) {
            for (int k = 1; k < l.length; k++) {
                String name = l[k];
                String[] parts = {l[k]};
                int colon = l[k].indexOf(':');
                if (colon > 0) {
                    name = l[k].substring(0, colon);
                    parts = l[k].substring(colon + 1).split("\\|");
                }
                java.util.List<String> ids = new java.util.ArrayList<>();
                for (String part : parts) {
                    for (Folder f : FOLDERS) if (f.name.equals(part)) java.util.Collections.addAll(ids, f.ids);
                }
                rg.add(new Region(l[0], name, ids.toArray(new String[0])));
            }
        }
        REGS = rg.toArray(new Region[0]);
        dirty = false;
    }

    // ------------------------------------------------------------ Kameraliste von foto-webcam.eu

    private static final String INDEX_URL = "https://www.foto-webcam.eu/";
    private static final int INDEX_FMT = 2;
    private static final long INDEX_MAX_AGE = 3 * 86400000L;

    private static java.io.File indexFile(Context c) {
        return new java.io.File(c.getFilesDir(), "cam_index.json");
    }

    private static java.util.Set<String> wantedSlugs() {
        java.util.Set<String> w = new java.util.HashSet<>();
        for (String[] r : REGIONS) java.util.Collections.addAll(w, words(r[3]));
        // auch die eingebauten foto-webcam-Kameras: Titel, Schlagwoerter und Hoehe fuer die Suche
        for (Cam bc : BASE) if (bc.id.startsWith("fw_")) w.add(bc.id.substring(3));
        return w;
    }

    /** true, wenn es noch keine gespeicherte Liste gibt oder sie aelter als 3 Tage ist. */
    static boolean indexStale(Context c) {
        java.io.File f = indexFile(c);
        // Liste ohne die eingebauten Kameras (aelter als Format 2): einmal neu laden
        if (Prefs.sp(c).getInt("cam_idx_fmt", 1) < INDEX_FMT) return true;
        return !f.exists() || System.currentTimeMillis() - f.lastModified() > INDEX_MAX_AGE;
    }

    /**
     * Uebersichtsseite von foto-webcam.eu laden, die eingebettete Kameraliste lesen und nur die ausgewaehlten
     * Kameras lokal speichern (Hintergrund-Thread). Wirft bei Fehler; dann bleibt die alte Liste.
     */
    static void fetchIndex(Context c) throws Exception {
        String h = Net.download(INDEX_URL, false);
        String key = "var metadata= new Object(";
        int i = h.indexOf(key);
        if (i < 0) throw new IOException("Keine Kameraliste gefunden");
        org.json.JSONObject root = (org.json.JSONObject) new org.json.JSONTokener(h.substring(i + key.length())).nextValue();
        org.json.JSONArray arr = root.getJSONArray("cams");
        java.util.Set<String> want = wantedSlugs();
        org.json.JSONArray out = new org.json.JSONArray();
        String[] keep = {"id", "name", "title", "keywords", "offline", "hidden", "imgurl", "link", "elevation", "partner"};
        for (int k = 0; k < arr.length(); k++) {
            org.json.JSONObject j = arr.getJSONObject(k);
            if (!want.contains(j.optString("id"))) continue;
            org.json.JSONObject o = new org.json.JSONObject();
            for (String f : keep) if (j.has(f)) o.put(f, j.get(f));
            out.put(o);
        }
        if (out.length() < 20) throw new IOException("Kameraliste unvollstaendig");
        java.io.File f = indexFile(c);
        java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(out.toString().getBytes("UTF-8"));
        }
        if (!tmp.renameTo(f)) {
            f.delete();
            if (!tmp.renameTo(f)) throw new IOException("Speichern fehlgeschlagen");
        }
        Prefs.sp(c).edit().putInt("cam_idx_fmt", INDEX_FMT).apply();
        dirty = true;
    }

    private static String hostOf(String url) {
        try {
            String h = Uri.parse(url).getHost();
            return h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) {
            return "";
        }
    }

    /** Gespeicherte Kameraliste lesen und in CAMS/FOLDERS uebernehmen (ohne Netz). */
    static void loadIndex(Context c) {
        java.util.Map<String, Cam> ex = new java.util.LinkedHashMap<>();
        try {
            java.io.File f = indexFile(c);
            if (f.exists()) {
                byte[] b = new byte[(int) f.length()];
                try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                    int n = 0, r;
                    while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
                }
                org.json.JSONArray arr = new org.json.JSONArray(new String(b, "UTF-8"));
                java.util.Set<String> baseIds = new java.util.HashSet<>();
                java.util.Map<String, Cam> baseById = new java.util.HashMap<>();
                for (Cam bc : BASE) {
                    baseIds.add(bc.id);
                    baseById.put(bc.id, bc);
                }
                for (int k = 0; k < arr.length(); k++) {
                    org.json.JSONObject j = arr.getJSONObject(k);
                    String slug = j.optString("id");
                    if (slug.isEmpty()) continue;
                    Cam own = baseById.get("fw_" + slug);
                    if (own != null) {
                        // eingebaute Kamera: nur Suchtext und Hoehe aus der Liste uebernehmen
                        own.elev = j.optInt("elevation", 0);
                        own.desc = j.optString("title") + " " + j.optString("keywords");
                        continue;
                    }
                    if (j.optBoolean("offline") || j.optBoolean("hidden")) continue;
                    String name = j.optString("name", slug);
                    String img = j.optString("imgurl");
                    String link = j.optString("link");
                    Cam cam;
                    if (!j.optBoolean("partner") && img.startsWith("https://www.foto-webcam.eu/webcam/" + slug + "/current/")) {
                        cam = foto(slug, name);
                    } else {
                        if (img.isEmpty()) continue;
                        String page = link.startsWith("http") ? link : "https://www.foto-webcam.eu/webcam/" + slug + "/";
                        cam = new Cam("fw_" + slug, name, hostOf(page), page, true, img);
                    }
                    cam.elev = j.optInt("elevation", 0);
                    cam.desc = j.optString("title") + " " + j.optString("keywords");
                    ex.put(cam.id, cam);
                }
            }
        } catch (Exception ignored) {
            ex.clear();
        }
        EXTRA = ex;
        rebuild();
    }

    static Cam byId(String id) {
        int i = indexOf(id);
        return i < 0 ? null : CAMS[i];
    }

    static int indexOf(String id) {
        Integer i = INDEX.get(id);
        return i == null ? -1 : i;
    }

    static Folder folderOf(Cam c) {
        for (Folder f : FOLDERS) for (String id : f.ids) if (id.equals(c.id)) return f;
        return null;
    }

    /** Erste Region, in der die Kamera steht (fuer "Land · Region" bei Favoriten und Suche), sonst null. */
    static Region regionOf(Cam c) {
        for (Region r : REGS) for (String id : r.ids) if (id.equals(c.id)) return r;
        return null;
    }

    // ------------------------------------------------------------ Einstellungen und Favoriten

    static final long FRESH_MS = 5 * 60000L;
    static final long LIMIT_BYTES = 50L * 1024 * 1024;

    /** Aktualisierung bei offener Ansicht in ms; 0 = nur von Hand. */
    static long intervalMs(Context c) {
        return Prefs.sp(c).getLong("cam_int", 60000L);
    }

    static void setIntervalMs(Context c, long ms) {
        Prefs.sp(c).edit().putLong("cam_int", ms).apply();
    }

    /** Tage, nach denen nicht angesehene Bilder geloescht werden. */
    static int keepDays(Context c) {
        return Prefs.sp(c).getInt("cam_keep", 14);
    }

    static void setKeepDays(Context c, int d) {
        Prefs.sp(c).edit().putInt("cam_keep", d).apply();
    }

    static boolean wifiOnly(Context c) {
        return Prefs.sp(c).getBoolean("cam_wifi", false);
    }

    static void setWifiOnly(Context c, boolean on) {
        Prefs.sp(c).edit().putBoolean("cam_wifi", on).apply();
    }

    /** false, wenn "nur im WLAN" gilt und gerade kein WLAN da ist. */
    static boolean mayFetch(Context c) {
        if (!wifiOnly(c)) return true;
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            android.net.NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && (nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)
                    || nc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET));
        } catch (Exception e) {
            return true;
        }
    }

    static java.util.Set<String> favs(Context c) {
        java.util.Set<String> r = new java.util.LinkedHashSet<>();
        String raw = Prefs.sp(c).getString("cam_fav", "");
        for (String p : raw.split(",")) if (!p.isEmpty()) r.add(p);
        return r;
    }

    static boolean isFav(Context c, Cam cam) {
        return favs(c).contains(cam.id);
    }

    static boolean toggleFav(Context c, Cam cam) {
        java.util.Set<String> f = favs(c);
        boolean on = !f.remove(cam.id);
        if (on) f.add(cam.id);
        Prefs.sp(c).edit().putString("cam_fav", android.text.TextUtils.join(",", f)).apply();
        return on;
    }

    /** Kamera wurde angesehen (fuers Aufraeumen). */
    static void viewed(Context c, Cam cam) {
        cp(c).edit().putLong("cam_v_" + cam.id, System.currentTimeMillis()).apply();
    }

    // ------------------------------------------------------------ Speicher

    private static File dir(Context c) {
        File dir = new File(c.getCacheDir(), "cams");
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    static long cacheSize(Context c) {
        long n = 0;
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) n += f.length();
        return n;
    }

    static void clearCache(Context c) {
        File[] fs = dir(c).listFiles();
        if (fs != null) for (File f : fs) f.delete();
    }

    private static String idOfFile(String name) {
        String n = name.endsWith(".jpg") ? name.substring(0, name.length() - 4) : name;
        return n.endsWith("_s") ? n.substring(0, n.length() - 2) : n;
    }

    /**
     * Aufraeumen: Favoriten und die fest eingebauten Kameras bleiben; alles andere wird nach keepDays ohne Ansehen
     * geloescht, danach (aelteste zuerst) bis das Limit eingehalten ist. Tempdateien werden immer entfernt.
     */
    static void cleanup(Context c) {
        dropOldStamps(c);
        File[] fs = dir(c).listFiles();
        if (fs == null) return;
        java.util.Set<String> keep = favs(c);
        for (Cam cam : BASE) keep.add(cam.id);
        long now = System.currentTimeMillis();
        long maxAge = keepDays(c) * 86400000L;
        java.util.List<File> rest = new java.util.ArrayList<>();
        long total = 0;
        for (File f : fs) {
            if (f.getName().endsWith(".tmp")) {
                f.delete();
                continue;
            }
            String id = idOfFile(f.getName());
            if (!keep.contains(id)) {
                long seen = Math.max(cp(c).getLong("cam_v_" + id, 0), 0);
                if (seen == 0) seen = f.lastModified();
                if (now - seen > maxAge) {
                    f.delete();
                    continue;
                }
                rest.add(f);
            }
            total += f.length();
        }
        if (total > LIMIT_BYTES) {
            java.util.Collections.sort(rest, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            for (File f : rest) {
                if (total <= LIMIT_BYTES) break;
                total -= f.length();
                f.delete();
            }
        }
    }

    /** Ergebnis eines Abrufs: Bild, Aufnahmezeit (0 = unbekannt), Abrufzeit, Fehlertext. */
    static final class Shot {
        Bitmap bmp;
        long taken;
        long fetched;
        boolean offline;
        /** Bild beim Abruf unveraendert; bmp bleibt dann leer, wenn der Aufrufer es nicht brauchte. */
        boolean unchanged;
        String err = "";
    }

    private static final Object LOCK = new Object();

    /** Zeitstempel je Kamera (Aufnahme, Abruf, angesehen) in eigener Datei: die Haupt-Einstellungen bleiben klein und schnell. */
    private static SharedPreferences cp(Context c) {
        return c.getSharedPreferences("bga_cams", Context.MODE_PRIVATE);
    }

    /** Alte Zeitstempel aus den Haupt-Einstellungen entfernen (einmalig, im Hintergrund). */
    private static void dropOldStamps(Context c) {
        SharedPreferences sp = Prefs.sp(c);
        if (sp.getBoolean("cam_stamps_moved", false)) return;
        SharedPreferences.Editor e = sp.edit();
        for (String k : new java.util.ArrayList<>(sp.getAll().keySet())) {
            if (k.startsWith("cam_f_") || k.startsWith("cam_t_") || k.startsWith("cam_v_")) e.remove(k);
        }
        e.putBoolean("cam_stamps_moved", true).apply();
    }

    /** Kleiner Speicher fuer fertig dekodierte Vorschaubilder: beim Zurueckscrollen entfaellt das erneute Dekodieren. */
    private static final android.util.LruCache<String, Bitmap> MEM = new android.util.LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };

    private Webcams() {}

    /** Schluessel der Bildvariante: Rasterbild (nur wo vorhanden) oder grosses Bild. */
    private static String key(Cam cam, boolean thumb) {
        return thumb && cam.thumb != null ? cam.id + "_s" : cam.id;
    }

    private static File file(Context c, Cam cam, boolean thumb) {
        return new File(dir(c), key(cam, thumb) + ".jpg");
    }

    /** Alter des gespeicherten Bildes in ms (Long.MAX_VALUE = nie geladen). */
    static long age(Context c, Cam cam, boolean thumb) {
        File f = file(c, cam, thumb);
        if (!f.exists()) return Long.MAX_VALUE;
        long t = cp(c).getLong("cam_f_" + key(cam, thumb), f.lastModified());
        return Math.max(0, System.currentTimeMillis() - t);
    }

    /** Zuletzt gespeichertes Bild (ohne Netz); bmp ist null, wenn es noch keins gibt. */
    static Shot cached(Context c, Cam cam, int maxW) {
        return cached(c, cam, maxW, false);
    }

    static Shot cached(Context c, Cam cam, int maxW, boolean thumb) {
        Shot s = new Shot();
        File f = file(c, cam, thumb);
        String k = key(cam, thumb);
        long mod = f.lastModified();
        String mk = mod > 0 && maxW <= 1000 ? k + "@" + maxW + "@" + mod : null;
        if (mk != null) s.bmp = MEM.get(mk);
        if (s.bmp == null) {
            synchronized (LOCK) {
                if (f.exists()) s.bmp = decode(f, maxW);
            }
            if (mk != null && s.bmp != null) MEM.put(mk, s.bmp);
        }
        if (f.exists()) {
            s.taken = cp(c).getLong("cam_t_" + k, 0);
            s.fetched = cp(c).getLong("cam_f_" + k, f.lastModified());
        }
        return s;
    }

    /** Aktuelles Bild holen (Hintergrund-Thread). Bei Fehler bleibt das gespeicherte Bild, offline = true. */
    static Shot refresh(Context c, Cam cam, int maxW) {
        return refresh(c, cam, maxW, false);
    }

    static Shot refresh(Context c, Cam cam, int maxW, boolean thumb) {
        return refresh(c, cam, maxW, thumb, true);
    }

    /**
     * wantOld = false: ist das Bild unveraendert, kommt kein dekodiertes Bild zurueck (unchanged = true);
     * so bleibt das regelmaessige Auffrischen der Liste ohne Dekodieren.
     */
    static Shot refresh(Context c, Cam cam, int maxW, boolean thumb, boolean wantOld) {
        File f = file(c, cam, thumb);
        String k = key(cam, thumb);
        Shot cur = new Shot();
        if (f.exists()) {
            cur.taken = cp(c).getLong("cam_t_" + k, 0);
            cur.fetched = cp(c).getLong("cam_f_" + k, f.lastModified());
        }
        if (!mayFetch(c)) {
            if (f.exists()) cur.bmp = cached(c, cam, maxW, thumb).bmp;
            cur.offline = true;
            cur.err = "nur im WLAN";
            return cur;
        }
        String err = "";
        String[] urls = thumb && cam.thumb != null ? new String[]{cam.thumb} : cam.urls;
        for (String url : urls) {
            try {
                Net.Img im = Net.image(url, f.exists() ? cur.taken : 0);
                long now = System.currentTimeMillis();
                if (im.notModified && f.exists()) {
                    cp(c).edit().putLong("cam_f_" + k, now).apply();
                    cur.fetched = now;
                    cur.unchanged = true;
                    if (wantOld) cur.bmp = cached(c, cam, maxW, thumb).bmp;
                    return cur;
                }
                if (!looksLikeImage(im.data)) {
                    err = "Kein Bild erhalten";
                    continue;
                }
                File tmp = new File(f.getPath() + ".tmp");
                synchronized (LOCK) {
                    try (FileOutputStream out = new FileOutputStream(tmp)) {
                        out.write(im.data);
                    }
                    if (!tmp.renameTo(f)) {
                        f.delete();
                        if (!tmp.renameTo(f)) throw new IOException("Speichern fehlgeschlagen");
                    }
                }
                long taken = im.modified > 0 && im.modified <= now + 60000 ? im.modified : 0;
                cp(c).edit().putLong("cam_t_" + k, taken).putLong("cam_f_" + k, now).apply();
                Shot s = new Shot();
                synchronized (LOCK) {
                    s.bmp = decode(f, maxW);
                }
                if (s.bmp == null) {
                    err = "Bild nicht lesbar";
                    f.delete();
                    continue;
                }
                s.taken = taken;
                s.fetched = now;
                return s;
            } catch (Exception e) {
                err = e.getMessage() == null ? e.toString() : e.getMessage();
            }
        }
        if (f.exists()) cur.bmp = cached(c, cam, maxW, thumb).bmp;
        cur.offline = true;
        cur.err = err;
        return cur;
    }

    /** JPEG (FF D8) oder PNG (89 50) – schuetzt vor Fehlerseiten, die als "Bild" ankommen. */
    private static boolean looksLikeImage(byte[] d) {
        return d != null && d.length > 8
                && ((d[0] & 0xFF) == 0xFF && (d[1] & 0xFF) == 0xD8 || (d[0] & 0xFF) == 0x89 && d[1] == 0x50);
    }

    private static Bitmap decode(File f, int maxW) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= maxW && maxW > 0) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            return BitmapFactory.decodeFile(f.getPath(), d);
        } catch (Throwable t) {
            return null;
        }
    }

    /** "14:20 Uhr · vor 12 Min." bzw. "gestern 18:05 Uhr". */
    static String when(long t) {
        if (t <= 0) return "";
        long diff = System.currentTimeMillis() - t;
        SimpleDateFormat hm = new SimpleDateFormat("HH:mm", Locale.GERMANY);
        String clock = hm.format(new Date(t)) + " Uhr";
        if (diff < 0) return clock;
        if (diff < 3600000L) return clock + " · vor " + Math.max(1, diff / 60000) + " Min.";
        Calendar a = Calendar.getInstance();
        Calendar b = Calendar.getInstance();
        b.setTimeInMillis(t);
        a.set(Calendar.HOUR_OF_DAY, 0); a.set(Calendar.MINUTE, 0); a.set(Calendar.SECOND, 0); a.set(Calendar.MILLISECOND, 0);
        b.set(Calendar.HOUR_OF_DAY, 0); b.set(Calendar.MINUTE, 0); b.set(Calendar.SECOND, 0); b.set(Calendar.MILLISECOND, 0);
        long days = Math.round((a.getTimeInMillis() - b.getTimeInMillis()) / 86400000.0);
        if (days <= 0) return "heute " + clock;
        if (days == 1) return "gestern " + clock;
        return new SimpleDateFormat("dd.MM.", Locale.GERMANY).format(new Date(t)) + " " + clock;
    }

    /** "vor 4 Min." / "vor 2 Std." / "vor 3 Tagen". */
    static String agoText(long t) {
        long diff = System.currentTimeMillis() - t;
        if (diff < 60000L) return "gerade eben";
        if (diff < 3600000L) return "vor " + diff / 60000L + " Min.";
        if (diff < 86400000L) return "vor " + diff / 3600000L + " Std.";
        long d = diff / 86400000L;
        return "vor " + d + (d == 1 ? " Tag" : " Tagen");
    }

    /** "Aufnahme vor 4 Min." bzw. "Abgerufen vor 4 Min." aus den gespeicherten Zeiten; leer, wenn es noch kein Bild gibt. */
    static String agoLabel(Context c, Cam cam, boolean thumb) {
        if (cam.link) return "";
        File f = file(c, cam, thumb);
        if (!f.exists()) return "";
        String k = key(cam, thumb);
        long taken = cp(c).getLong("cam_t_" + k, 0);
        if (taken > 0) return "Aufnahme " + agoText(taken);
        return "Abgerufen " + agoText(cp(c).getLong("cam_f_" + k, f.lastModified()));
    }

    /** Link dieser Kamera ueber das Teilen-Menue weitergeben. */
    static void share(android.app.Activity a, Cam cam) {
        try {
            android.content.Intent s = new android.content.Intent(android.content.Intent.ACTION_SEND);
            s.setType("text/plain");
            s.putExtra(android.content.Intent.EXTRA_SUBJECT, cam.name);
            s.putExtra(android.content.Intent.EXTRA_TEXT, cam.name + " (" + cam.source + ")\n" + cam.page);
            a.startActivity(android.content.Intent.createChooser(s, "Webcam teilen"));
        } catch (Exception ignored) {
        }
    }

    /** Statuszeile unter dem Bild. */
    static String status(Shot s) {
        if (s.bmp == null) return s.offline ? "Kein Bild verfügbar" + (s.err.isEmpty() ? "" : " (" + s.err + ")") : "Lade …";
        String base = s.taken > 0 ? "Aufnahme " + when(s.taken) : "Abgerufen " + when(s.fetched);
        return s.offline ? base + "  ·  offline (gespeichertes Bild)" : base;
    }
}
