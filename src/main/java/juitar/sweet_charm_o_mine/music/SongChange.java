package juitar.sweet_charm_o_mine.music;

import juitar.sweet_charm_o_mine.combat.Groove;
import juitar.sweet_charm_o_mine.music.Backline.Song;

/** The server announces a change ahead of the downbeat. The audio clock never restarts on a weapon swap. */
public record SongChange(Song current, Song next, long at) {
    public static SongChange settled(Song song) { return new SongChange(song, song, 0); }

    public Song at(long now) { return now >= at ? next : current; }

    public SongChange select(Song requested, long now, Groove clock) {
        Song audible = at(now);
        if (clock == null || clock.level() == 0 || (now - clock.start()) % Groove.BAR == 0) {
            return requested == current && requested == next ? this : settled(requested);
        }
        if (requested == next && now < at) return this;
        if (audible == requested) return current == next ? this : settled(requested);
        long downbeat = now + Groove.BAR - Math.floorMod(now - clock.start(), Groove.BAR);
        return new SongChange(audible, requested, downbeat);
    }
}
