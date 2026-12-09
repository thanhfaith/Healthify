package com.thanhfaith.healthify;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.components.Component;
import com.google.firebase.components.ComponentRegistrar;
import com.google.firebase.iid.internal.FirebaseInstanceIdInternal;

import java.util.Collections;
import java.util.List;

/** Supplies the optional notification token in the local callable request. */
public final class LocalInstanceIdRegistrar implements ComponentRegistrar {
    @Override
    public List<Component<?>> getComponents() {
        return Collections.singletonList(Component.of(new FirebaseInstanceIdInternal() {
            @Override public String getId() { return "healthify-local"; }
            @Override public String getToken() { return null; }
            @Override public Task<String> getTokenTask() { return Tasks.forResult(null); }
            @Override public void deleteToken(String sender, String scope) {}
            @Override public void addNewTokenListener(NewTokenListener listener) {}
        }, FirebaseInstanceIdInternal.class));
    }
}
