package ru.maxweather;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

final class CityCatalog {
    static String nearest(InputStream source, double latitude, double longitude) throws IOException {
        // Справочник GeoNames упорядочен по широте, координаты записаны в сотых долях градуса.
        // Возвращаем только название: точка прогноза остаётся исходной точкой GPS.
        double closest = 20 * 20;
        String result = null;
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(source, 16384))) {
            int count = input.readInt();
            if (count < 0 || count > 1000000) throw new IOException("catalog size");
            for (int index = 0; index < count; index++) {
                double cityLatitude = input.readShort() / 100.0;
                double cityLongitude = input.readShort() / 100.0;
                int length = input.readUnsignedByte();
                if (cityLatitude > latitude + .19) break;
                double dy = (cityLatitude - latitude) * 111.2;
                double longitudeDistance = Math.abs(cityLongitude - longitude);
                longitudeDistance = Math.min(longitudeDistance, 360 - longitudeDistance);
                double dx = longitudeDistance * Math.cos(Math.toRadians(latitude)) * 111.2;
                double distance = dx * dx + dy * dy;
                if (distance < closest) {
                    byte[] bytes = new byte[length];
                    input.readFully(bytes);
                    String name = new String(bytes, StandardCharsets.UTF_8).trim();
                    if (!name.isEmpty()) { result = name; closest = distance; }
                } else if (input.skipBytes(length) != length) throw new EOFException();
            }
        }
        return result;
    }
}
