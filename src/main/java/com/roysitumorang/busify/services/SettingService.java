package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.Setting;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.SettingRepository;
import java.util.UUID;

/** The company's settings. Rules: docs/specs/02-master-data.md. */
public final class SettingService {
    private final Database database;
    private final SettingRepository settingRepository;
    private final CompanyClock clock;

    public SettingService(Database database, SettingRepository settingRepository, CompanyClock clock) {
        this.database = database;
        this.settingRepository = settingRepository;
        this.clock = clock;
    }

    public Setting find() {
        return settingRepository.find(database);
    }

    public Setting update(Setting setting, UUID updatedBy) {
        return settingRepository.update(database, setting, updatedBy, clock.now());
    }
}
