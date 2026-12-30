package com.roysitumorang.busify.controllers;

import com.roysitumorang.busify.models.Role;
import com.roysitumorang.busify.models.User;
import com.roysitumorang.busify.router.Access;
import com.roysitumorang.busify.router.Request;
import com.roysitumorang.busify.router.Response;
import com.roysitumorang.busify.router.Router;
import com.roysitumorang.busify.sanitizers.UserSanitizer;
import com.roysitumorang.busify.services.UserService;

/** Signing in, the own account, and the accounts an owner manages. */
public final class UserController implements Controller {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @Override
    public void mount(Router router) {
        router.post("/v1/users/sign_in", Access.PUBLIC, this::signIn)
                .delete("/v1/users/sign_out", Access.SIGNED_IN, this::signOut)
                .get("/v1/users/me", Access.SIGNED_IN, this::showMe)
                .put("/v1/users/me/password", Access.SIGNED_IN, this::changeOwnPassword)
                .get("/v1/users", Access.OWNER, this::index)
                .post("/v1/users", Access.OWNER, this::create)
                .get("/v1/users/{id}", Access.OWNER, this::show)
                .put("/v1/users/{id}", Access.OWNER, this::update)
                .put("/v1/users/{id}/password", Access.OWNER, this::setPassword)
                .delete("/v1/users/{id}", Access.OWNER, this::delete);
    }

    private Response signIn(Request request) {
        UserSanitizer.SignIn input = UserSanitizer.signIn(request.body());
        return Response.ok("signed in", userService.signIn(input.username(), input.password()));
    }

    private Response signOut(Request request) {
        userService.signOut(request.currentUser());
        return Response.noContent();
    }

    private Response showMe(Request request) {
        return Response.ok(userService.findUser(request.currentUser().id()));
    }

    private Response changeOwnPassword(Request request) {
        UserSanitizer.PasswordChange input = UserSanitizer.ownPassword(request.body());
        userService.changeOwnPassword(request.currentUser(), input.currentPassword(), input.newPassword());
        return Response.noContent();
    }

    private Response index(Request request) {
        User.Filter filter = new User.Filter(request.query("q"), request.queryChoice("role", Role.class));
        return Response.ok(userService.findUsers(filter, request.page()));
    }

    private Response create(Request request) {
        User.Input input = UserSanitizer.newUser(request.body());
        return Response.created("user created", userService.create(input, request.currentUser().id()));
    }

    private Response show(Request request) {
        return Response.ok(userService.findUser(request.pathId("user")));
    }

    private Response update(Request request) {
        User.Input input = UserSanitizer.existingUser(request.body());
        return Response.ok("user updated", userService.update(request.pathId("user"), input, request.currentUser()));
    }

    private Response setPassword(Request request) {
        String newPassword = UserSanitizer.newPassword(request.body());
        userService.setPassword(request.pathId("user"), newPassword, request.currentUser());
        return Response.noContent();
    }

    private Response delete(Request request) {
        userService.delete(request.pathId("user"), request.currentUser());
        return Response.noContent();
    }
}
