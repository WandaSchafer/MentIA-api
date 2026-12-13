package com.mentia.gamification;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Posiciones de un grupo de liga y quién sube o baja (E2-10). Ordena por XP de la semana, después por días con
 * actividad. Suben las primeras {@code promoteShare} posiciones (redondeado) que hayan sumado XP, y bajan las
 * últimas {@code demoteShare}. En la primera liga nadie baja y en la última nadie sube. Función pura.
 */
final class LeagueStandings {

    enum Zone {
        PROMOTE,
        STAY,
        DEMOTE
    }

    record Member(UUID userId, int xp, int activeDays) {
    }

    record Standing(int position, Member member, Zone zone) {
    }

    private LeagueStandings() {
    }

    static int promoteCount(int members, double share) {
        return (int) Math.round(members * share);
    }

    /** @param members ya ordenados de mayor a menor */
    static List<Standing> compute(List<Member> members, int tier, int maxTier, double promoteShare,
            double demoteShare) {
        int n = members.size();
        int promote = promoteCount(n, promoteShare);
        int demote = promoteCount(n, demoteShare);
        List<Standing> standings = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Member member = members.get(i);
            int position = i + 1;
            Zone zone = Zone.STAY;
            if (position <= promote && member.xp() > 0 && tier < maxTier) {
                zone = Zone.PROMOTE;
            } else if (position > n - demote && position > promote && tier > 1) {
                zone = Zone.DEMOTE;
            }
            standings.add(new Standing(position, member, zone));
        }
        return standings;
    }

    static int nextTier(Zone zone, int tier) {
        return switch (zone) {
            case PROMOTE -> tier + 1;
            case DEMOTE -> tier - 1;
            case STAY -> tier;
        };
    }
}
