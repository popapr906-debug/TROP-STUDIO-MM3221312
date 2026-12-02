package com.troppda.mod.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/**
 * Сервер -> клиент: состояние группы игрока.
 * Отправляется при логине, после каждой мутации группы
 * и при доставке приглашения.
 */
public record S2CGroupStatusPacket(
        boolean inGroup,
        int groupId,
        String leaderUuid,
        String leaderName,
        List<Member> members,
        boolean hasInvite,
        String inviterName) {

    public record Member(String uuid, String name, boolean online) { }

    /** Удобный конструктор "группы нет". */
    public static S2CGroupStatusPacket empty(boolean hasInvite, String inviterName) {
        return new S2CGroupStatusPacket(false, -1, "", "", List.of(), hasInvite, inviterName);
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeBoolean(inGroup);
        buf.writeVarInt(groupId);
        buf.writeUtf(leaderUuid, 36);
        buf.writeUtf(leaderName, 16);
        buf.writeVarInt(members.size());
        for (Member m : members) {
            buf.writeUtf(m.uuid(), 36);
            buf.writeUtf(m.name(), 16);
            buf.writeBoolean(m.online());
        }
        buf.writeBoolean(hasInvite);
        buf.writeUtf(inviterName, 16);
    }

    public static S2CGroupStatusPacket decode(FriendlyByteBuf buf) {
        boolean inGroup = buf.readBoolean();
        int groupId = buf.readVarInt();
        String leaderUuid = buf.readUtf(36);
        String leaderName = buf.readUtf(16);
        int size = Math.min(buf.readVarInt(), 3); // группа никогда не больше 3
        List<Member> members = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            members.add(new Member(buf.readUtf(36), buf.readUtf(16), buf.readBoolean()));
        }
        boolean hasInvite = buf.readBoolean();
        String inviterName = buf.readUtf(16);
        return new S2CGroupStatusPacket(inGroup, groupId, leaderUuid, leaderName,
                members, hasInvite, inviterName);
    }
}
