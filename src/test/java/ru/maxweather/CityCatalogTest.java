package ru.maxweather;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.*;

public class CityCatalogTest {
    private byte[] catalog(Object[]... rows) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            output.writeInt(rows.length);
            for (Object[] row : rows) {
                byte[] name = ((String) row[2]).getBytes(StandardCharsets.UTF_8);
                output.writeShort((int) Math.round((Double) row[0] * 100));
                output.writeShort((int) Math.round((Double) row[1] * 100));
                output.writeByte(name.length);
                output.write(name);
            }
        }
        return bytes.toByteArray();
    }

    @Test public void closestCityUsesUtf8Name() throws Exception {
        byte[] data = catalog(new Object[]{55.65, 37.62, "Дальний"}, new Object[]{55.75, 37.62, "Москва"});
        assertEquals("Москва", CityCatalog.nearest(new ByteArrayInputStream(data), 55.7512, 37.6215));
    }

    @Test public void distantCityIsNotMisreportedAsLocal() throws Exception {
        byte[] data = catalog(new Object[]{55.75, 37.62, "Москва"});
        assertNull(CityCatalog.nearest(new ByteArrayInputStream(data), 54.0, 37.62));
    }

    @Test public void longitudeWrapIsHandledAtDateLine() throws Exception {
        byte[] data = catalog(new Object[]{60.0, 179.99, "Город"});
        assertEquals("Город", CityCatalog.nearest(new ByteArrayInputStream(data), 60.0, -179.99));
    }

    @Test public void emptyCatalogReturnsNoName() throws Exception {
        assertNull(CityCatalog.nearest(new ByteArrayInputStream(catalog()), 55.75, 37.62));
    }

    @Test(expected = IOException.class) public void truncatedCatalogIsRejected() throws Exception {
        CityCatalog.nearest(new ByteArrayInputStream(new byte[]{0, 0, 0, 1, 0}), 55.75, 37.62);
    }

    @Test public void bundledDataFindsMoscowAndTula() throws Exception {
        assertEquals("Москва", CityCatalog.nearest(new FileInputStream("src/main/assets/cities.bin"), 55.75, 37.62));
        assertEquals("Тула", CityCatalog.nearest(new FileInputStream("src/main/assets/cities.bin"), 54.19, 37.62));
    }
}
