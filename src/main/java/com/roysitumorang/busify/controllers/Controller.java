package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.router.Router;

/** Adds its routes to the router. */
public interface Controller {
    void mount(Router router);
}
