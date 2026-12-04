package com.edlin.jobplatform.service;

/** Who is calling: used to make sure normal users only see their own jobs. */
public record Requester(String username, boolean admin) {

    public boolean canAccess(String jobOwner) {
        return admin || username.equals(jobOwner);
    }
}
