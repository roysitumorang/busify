package com.roysitumorang.busify.services;

import com.roysitumorang.busify.helper.ApplicationException;
import com.roysitumorang.busify.helper.CompanyClock;
import com.roysitumorang.busify.models.City;
import com.roysitumorang.busify.models.Page;
import com.roysitumorang.busify.models.PageRequest;
import com.roysitumorang.busify.models.Province;
import com.roysitumorang.busify.models.Terminal;
import com.roysitumorang.busify.repositories.Database;
import com.roysitumorang.busify.repositories.LocationRepository;
import java.util.UUID;

/** Provinces, their cities, and the terminals in them. Rules: docs/specs/02-master-data.md. */
public final class LocationService {
    private final Database database;
    private final LocationRepository locationRepository;
    private final CompanyClock clock;

    public LocationService(Database database, LocationRepository locationRepository, CompanyClock clock) {
        this.database = database;
        this.locationRepository = locationRepository;
        this.clock = clock;
    }

    public Page<Province> findProvinces(String keyword, PageRequest page) {
        return locationRepository.findProvinces(database, keyword, page);
    }

    public Province findProvince(UUID id) {
        return locationRepository.findProvince(database, id)
                .orElseThrow(() -> ApplicationException.notFound("province"));
    }

    public Province createProvince(Province.Input input, UUID createdBy) {
        return findProvince(locationRepository.insertProvince(database, input, createdBy, clock.now()));
    }

    public Province updateProvince(UUID id, Province.Input input, UUID updatedBy) {
        findProvince(id);
        locationRepository.updateProvince(database, id, input, updatedBy, clock.now());
        return findProvince(id);
    }

    public void deleteProvince(UUID id, UUID deletedBy) {
        // MST-01
        if (locationRepository.hasCities(database, id)) {
            throw ApplicationException.ruleBroken("the province still has cities");
        }
        locationRepository.deleteProvince(database, id, deletedBy, clock.now());
    }

    public Page<City> findCities(City.Filter filter, PageRequest page) {
        return locationRepository.findCities(database, filter, page);
    }

    public City findCity(UUID id) {
        return locationRepository.findCity(database, id).orElseThrow(() -> ApplicationException.notFound("city"));
    }

    public City createCity(City.Input input, UUID createdBy) {
        findProvince(input.provinceId());
        return findCity(locationRepository.insertCity(database, input, createdBy, clock.now()));
    }

    public City updateCity(UUID id, City.Input input, UUID updatedBy) {
        findCity(id);
        findProvince(input.provinceId());
        locationRepository.updateCity(database, id, input, updatedBy, clock.now());
        return findCity(id);
    }

    public void deleteCity(UUID id, UUID deletedBy) {
        // MST-01
        if (locationRepository.hasTerminals(database, id)) {
            throw ApplicationException.ruleBroken("the city still has terminals");
        }
        locationRepository.deleteCity(database, id, deletedBy, clock.now());
    }

    public Page<Terminal> findTerminals(Terminal.Filter filter, PageRequest page) {
        return locationRepository.findTerminals(database, filter, page);
    }

    public Terminal findTerminal(UUID id) {
        return locationRepository.findTerminal(database, id)
                .orElseThrow(() -> ApplicationException.notFound("terminal"));
    }

    public Terminal createTerminal(Terminal.Input input, UUID createdBy) {
        findCity(input.cityId());
        return findTerminal(locationRepository.insertTerminal(database, input, createdBy, clock.now()));
    }

    public Terminal updateTerminal(UUID id, Terminal.Input input, UUID updatedBy) {
        findTerminal(id);
        findCity(input.cityId());
        locationRepository.updateTerminal(database, id, input, updatedBy, clock.now());
        return findTerminal(id);
    }

    public void deleteTerminal(UUID id, UUID deletedBy) {
        // MST-01
        if (locationRepository.hasRoutes(database, id)) {
            throw ApplicationException.ruleBroken("a route still stops at the terminal");
        }
        locationRepository.deleteTerminal(database, id, deletedBy, clock.now());
    }
}
