package org.example.roadplanningridematchingspringboot;

import org.example.roadplanningridematchingspringboot.service.MapImportService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

@Component
public class MapStartupLoader implements ApplicationRunner {

    private final MapImportService mapImportService;
    private final String mapFilePath;

    // @Value reads a property from application.properties or CLI args (defaults to empty)
    public MapStartupLoader(MapImportService mapImportService,
                            @Value("${app.map.file:}") String mapFilePath) {
        this.mapImportService = mapImportService;
        this.mapFilePath = mapFilePath;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!mapFilePath.isBlank()) {
            mapImportService.importFromFile(Path.of(mapFilePath));
        }
    }
}