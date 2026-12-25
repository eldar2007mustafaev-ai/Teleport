package com.teleport.so2.p0;

import com.teleport.so2.*;
import com.teleport.so2.p2.*;
import com.teleport.so2.p4.*;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * Smart Factory Settings Snapshot & Exact Rollback Library (Android 10-16):
 * Captures each device's true stock `settings get <ns> <key>` values BEFORE first modification
 * in a single batched Shizuku shell pass, and restores those exact factory values on disable/stop
 * instead of writing hardcoded defaults.
 */
final class OemSettingsSnapshotLib {

    private static final String PREF_NAME = StrVault.d(29844, new byte[]{48,-38,-19,-111,-103,15,71,16,-16,56,-16,-110,101,111,6,-48,20,69,-17,27,86,48,-60});
    private static final String NULL_SENTINEL = StrVault.d(33441, new byte[]{-48,-78,36,1,54,37,66,118});
    private static final Object SNAP_LOCK = new Object();

    static final String[][] REFRESH_KEYS = new String[][]{
            {StrVault.d(37038, new byte[]{49,-108,105,71,-55,91}), StrVault.d(40635, new byte[]{69,-11,-4,-98,-15,-49,13,90,-123})},
            {StrVault.d(44232, new byte[]{-98,-119,-30,-1,-57,30}), StrVault.d(47829, new byte[]{-113,-33,-66,-25,-118,-51,80,90,24,-126,-31,-26,67,-10,108,-65})},
            {StrVault.d(51426, new byte[]{-108,-46,36,-118,-118,-39}), StrVault.d(55023, new byte[]{11,-22,-49,34,56,41,110,68,97,-123,119,6,-86,-70,88,97,26})},
            {StrVault.d(58620, new byte[]{32,-79,86,23,107,73}), StrVault.d(4217, new byte[]{15,-93,-105,-87,11,-55,-38,-74,-117,104,119,73,-106,58,76,12,75})},
            {StrVault.d(7814, new byte[]{114,-120,-120,-82,-65,80}), StrVault.d(11411, new byte[]{56,-78,103,-34,59,-19,-105,-124,-9,28,-2,-26,-4,108,-12,-54,53})},
            {StrVault.d(15008, new byte[]{34,-29,-1,-119,58,80}), StrVault.d(18605, new byte[]{-40,-7,-40,42,-63,84,-7,25,-73,-78,-18,-120,-97,66,-128,-9,-123})},
            {StrVault.d(22202, new byte[]{-117,-116,124,91,60,-121}), StrVault.d(25799, new byte[]{105,-17,-4,-38,-91,-104,-51,27,19,-105,-27,-39,-59,103,-8,73,-52})},
            {StrVault.d(29396, new byte[]{-88,-100,57,-4,-116,-17}), StrVault.d(32993, new byte[]{22,-28,13,-92,-102,-119,34,-116,83,13,78,-90,-72,-35,-114,13,71})},
            {StrVault.d(36590, new byte[]{-62,117,-89,-61,-10,-86}), StrVault.d(40187, new byte[]{-89,123,-61,41,111,74,-9,46,70,70,88,-52,52,-116,-64,-104,-117})},
            {StrVault.d(43784, new byte[]{67,117,-53,-100,-37,-6}), StrVault.d(47381, new byte[]{20,106,-95,-52,-58,34,-113,-25,82,-59,-111,63,-21,113,36,23,43,53,8,89,-110,-118,-14,-47,-73,-31,14,-41,-65,97,-115,-47,9,50,-91})},
            {StrVault.d(50978, new byte[]{-52,10,13,120,59,45}), StrVault.d(54575, new byte[]{79,-119,-6,-81,-128,-107,22,-125,71,-57,-69,-67,91,-70,12,-123,74,-68,-5,99,-22,18,8,-20,122,-118,113})},
            {StrVault.d(58172, new byte[]{-24,-51,111,20,-9,125}), StrVault.d(3769, new byte[]{-44,96,35,80,-26,108,38,15,47,-9,60,0,10,90,-80,111,35,57,106,127,41,-101,-57})},
            {StrVault.d(7366, new byte[]{-14,60,-6,65,57,44}), StrVault.d(10963, new byte[]{28,20,54,113,-70,-4,-32,114,-8,-52,44,-117,25,-1,-64,90,45,78,43,-124,-21,71,71,-51,-48,34,-15,-13,-34})},
            {StrVault.d(14560, new byte[]{-98,70,-4,-20,-2,89}), StrVault.d(18157, new byte[]{72,84,4,-93,109,88,-39,-125,-13,-46,-16,101,111,-87,-112,-74,-104,57,64,54,9,90,-59,81,-125,-74,-86,-8,88})},
            {StrVault.d(21754, new byte[]{24,76,-34,-79,21,99}), StrVault.d(25351, new byte[]{9,-36,-77,31,-12,-44,96,37,20,39,52,103,81,-81,33,-118,-21})},
            {StrVault.d(28948, new byte[]{45,-36,122,118,72,-13}), StrVault.d(32545, new byte[]{101,-15,-21,95,-1,56,-106,-7,-76,-25,77,-64,-22,86,7,-112,35,91,30,50,-41,117})},
            {StrVault.d(36142, new byte[]{66,53,-60,22,-62,-66}), StrVault.d(39739, new byte[]{-42,-80,-107,-34,-84,99,-23,118,106,4,11,98,-14,-17,121,-55,2,-46,-43,-96,-3,71})}
    };

    static final String[][] GPU_KEYS = new String[][]{
            {StrVault.d(43336, new byte[]{24,-24,-91,-39,-39,115}), StrVault.d(46933, new byte[]{-101,-49,67,-112,85,104,71,9,-99,-19,-28,93,106,105,100,-115,-3,78,119})},
            {StrVault.d(50530, new byte[]{45,11,118,20,-80,-28}), StrVault.d(54127, new byte[]{-7,-59,-1,-107,-18,68,-41,-67,-58,-116,-44,29,36,-21,-5,-14,4,42,-24,4})},
            {StrVault.d(57724, new byte[]{113,-40,-63,97,-11,60}), StrVault.d(61321, new byte[]{21,-37,-92,-29,122,78,103,-15,81,-56,30,18,-78,40,38})},
            {StrVault.d(6918, new byte[]{-65,4,3,47,-38,-43}), StrVault.d(10515, new byte[]{-16,-50,52,-118,126,-124,-32,122,-22,-108})},
            {StrVault.d(14112, new byte[]{-25,-53,33,-48,84,112}), StrVault.d(17709, new byte[]{64,73,59,47,-112,-48,-8,18,-61,26,68,67,58,-112,-16,76,-75,64,-95,-62})},
            {StrVault.d(21306, new byte[]{80,-95,55,23,-74,-41}), StrVault.d(24903, new byte[]{-19,19,-80,106,39,122,-85,-38,-15,-86,5,105,94,-91,-96,69,107,100,26,14,124})},
            {StrVault.d(28500, new byte[]{38,40,-112,-83,84,16}), StrVault.d(32097, new byte[]{-103,110,17,15,62,-123,-61,54,-68,116,-105,-97,-32,-53,-48,-47,94,-120,120})},
            {StrVault.d(35694, new byte[]{19,-44,-23,14,-105,-38}), StrVault.d(39291, new byte[]{-128,-98,-14,108,-107,3,29,-19,31,-72,7,-96,6,46,109,-14,104,-29,-91,112,-58,45,81,-24,44,-110,-15,56,-73,-78,-92})},
            {StrVault.d(42888, new byte[]{17,109,50,-5,37,-97}), StrVault.d(46485, new byte[]{-101,-46,-107,72,-91,112,71,-99,112,53,-27,11,89,-36,70,101,-88,-14,93,-47,-116,95,-116,-7,9,-32,-8,-75,-62})},
            {StrVault.d(50082, new byte[]{-114,-110,36,4,69,-14}), StrVault.d(53679, new byte[]{13,93,-60,-81,46,67,-61,9,-10,-107,110,-71,78,-6})},
            {StrVault.d(57276, new byte[]{-10,22,-106,22,118,-75}), StrVault.d(60873, new byte[]{101,-15,-64,75,3,111,-11,125,18,28,-81,-98,-37,-27})},
            {StrVault.d(6470, new byte[]{-52,-60,64,50,38,121}), StrVault.d(10067, new byte[]{36,-8,11,-37,84,88,2,-78,-84,-85,-38,95,-90,66})},
            {StrVault.d(13664, new byte[]{32,76,-110,119,-9,121}), StrVault.d(17261, new byte[]{-121,-108,93,17,99,-25,69,47,81,60,71,39,41,105,-107})},
            {StrVault.d(20858, new byte[]{77,-19,36,71,117,-32}), StrVault.d(24455, new byte[]{50,56,103,-26,100,-18,-73,2,-82,69,-105,-108,3,39,-85,-73,18,84,92})}
    };

    static final String[][] THERMAL_KEYS = new String[][]{
            {StrVault.d(28052, new byte[]{31,-52,-115,109,105,1}), StrVault.d(31649, new byte[]{117,-117,92,-45,16,-70,-31,73,-21,-43,106,106,-73,43,-20,-109,-86,-96,40})},
            {StrVault.d(35246, new byte[]{-96,7,-82,-24,-48,-18}), StrVault.d(38843, new byte[]{109,103,108,115,91,97,-114,12,-2,46,41,-35,-44,67,-93,63,-96,-44,-63})},
            {StrVault.d(42440, new byte[]{-35,-49,7,-14,50,14}), StrVault.d(46037, new byte[]{-66,82,-57,-26,36,-14,-112,86,2,101,-61,-16,-21,-35,-44,62,-79,106,84,-36,-80,-120,77,-28})},
            {StrVault.d(49634, new byte[]{87,22,1,-51,-59,19}), StrVault.d(53231, new byte[]{52,-52,122,-117,109,-77,41,-61,73,12,81,-70,-15,60,-63,-49,75,17,-24,69,71,106,55})},
            {StrVault.d(56828, new byte[]{-97,23,-61,-6,-98,-113}), StrVault.d(60425, new byte[]{97,-101,-12,15,63,-95,-112,78,79,7,27,-71,-32,69,-5,-11,26,-99,-88,-76})},
            {StrVault.d(6022, new byte[]{77,-96,45,-110,67,120}), StrVault.d(9619, new byte[]{-12,67,84,-22,-79,-96,-66,22,-65,55,-68,89,-3,-56,25,23,7,-29,117,-74})},
            {StrVault.d(13216, new byte[]{-71,-107,124,-21,56,8}), StrVault.d(16813, new byte[]{-71,124,-25,95,26,43,-119,-97,6,69,23,79,120,37,99,-105,-30,-101,7,-44,-60,2,-74,44,33,40})},
            {StrVault.d(20410, new byte[]{82,9,-51,112,91,60}), StrVault.d(24007, new byte[]{43,47,-41,100,-116,-122,33,75,0,-50,-26,49,-103,-43,52,-31,118,22,-89,12,-68,-44,-89,-15,-99,-33})},
            {StrVault.d(27604, new byte[]{19,125,-86,122,-46,32}), StrVault.d(31201, new byte[]{-13,81,59,52,36,-40,-45,-121,-62,-81,92,-76,-17,108,72,87,-80,-66,-15,23,-86,-47,-124,63,58,-61,73})},
            {StrVault.d(34798, new byte[]{73,114,20,5,-6,-113}), StrVault.d(38395, new byte[]{-72,-48,-75,-101,111,109,-68,37,9,18,10,86,99,-101,126,-68,88,125,-22,-91,-1,22,94,45,-117,97,-91})},
            {StrVault.d(41992, new byte[]{-10,-38,-32,-106,43,-53}), StrVault.d(45589, new byte[]{-43,43,-89,-11,84,-39,-24,46,88,-81})},
            {StrVault.d(49186, new byte[]{95,-21,-90,81,54,-90}), StrVault.d(52783, new byte[]{75,81,-97,78,68,77,63,101,-59,66,52,-18,108,-13,-105,-125,49,22,-67,-111,-3,-20,95,-93})},
            {StrVault.d(56380, new byte[]{99,-85,80,-36,27,-89}), StrVault.d(59977, new byte[]{-70,97,-120,107,36,35,-2,65,47,67,-39,112,-25,-37,-98,-53,99,-25,-105,-18,-81,-18,-126,-45,5,-115,18,61,76,81,-14})},
            {StrVault.d(5574, new byte[]{9,-51,-53,67,39,97}), StrVault.d(9171, new byte[]{-70,-61,108,-28,-5,-59,89,-45,-9,85,67,74,15,-21,2,57,-26,54,13,80,-75,96,11,88,100,36,-15,-115,106})},
            {StrVault.d(12768, new byte[]{21,-76,105,43,-115,-87}), StrVault.d(16365, new byte[]{-71,-52,-70,-91,6,-73,107,-95,-14,114,108,-102,-93,-23})}
    };

    static final String[][] CPU_KEYS = new String[][]{
            {StrVault.d(19962, new byte[]{19,-48,-13,-36,32,-99}), StrVault.d(23559, new byte[]{-92,-68,84,123,-74,28,125,-49,19})},
            {StrVault.d(27156, new byte[]{-108,-88,-45,98,-18,-27}), StrVault.d(30753, new byte[]{-115,-13,4,-13,83,98,-82,-86,74,-73,49,-12,-41,48,117,63,73,92,-112,108,59,98,-11,124,31,-28,80,-86,-13,27,-127,-60,-57,-20,-74})},
            {StrVault.d(34350, new byte[]{-63,11,-67,-123,-79,114}), StrVault.d(37947, new byte[]{-50,-99,-3,-56,69,-115,-118,75,17,-111,-45,71,59,99,42,-53,-38,-99,-125,41,16,-34})},
            {StrVault.d(41544, new byte[]{-1,115,82,-30,20,-86}), StrVault.d(45141, new byte[]{95,-118,-30,20,-73,55,-6,78,102,41,2,58,80,116,-50,-8,-53,-126,-89,-109,-80,-2,-92,-3,98,-12})},
            {StrVault.d(48738, new byte[]{88,98,83,-83,-77,-1}), StrVault.d(52335, new byte[]{-3,27,60,114,-62,-99,12,-89,-93,30,-38,126,67,113,60,-84,-47,-45,80,-19,-51,83,12})},
            {StrVault.d(55932, new byte[]{96,106,-54,-32,100,-90}), StrVault.d(59529, new byte[]{105,111,-15,-49,0,50,51,-113,59,82,29,-96,-48,-15,17,56,-32,118,1,-96,-68,124,82,-107,37,102,90})},
            {StrVault.d(5126, new byte[]{-22,-7,108,53,50,-42}), StrVault.d(8723, new byte[]{102,8,117,51,-97,79,-118,-35,103,116,-93,11,-46,-2,98,47,-75,-12,-104,47,-115,6,-74,-34,-121,72,126})},
            {StrVault.d(12320, new byte[]{106,-24,46,-118,-114,113}), StrVault.d(15917, new byte[]{-55,-98,73,-60,90,-9,21,65,-27,-55})},
            {StrVault.d(19514, new byte[]{-77,78,-72,-104,49,-48}), StrVault.d(23111, new byte[]{93,-91,-117,-126,48,23,118,-118,-65,104,-5,93,-81,9,-25,-94,-123,8,-109,-109,47,-33,19,-75})},
            {StrVault.d(26708, new byte[]{-75,73,85,34,-29,57}), StrVault.d(30305, new byte[]{-78,111,34,-60,27,100,-42,-87,25,-5,26,62,-59,-70,19,-128,-61,-15,-29})},
            {StrVault.d(33902, new byte[]{-82,-53,18,79,10,21}), StrVault.d(37499, new byte[]{-9,42,48,-65,105,-27,-73,-5,71,-84,-51,0,-25,27,-67,17,-81,-28,-50})},
            {StrVault.d(41096, new byte[]{-48,-77,11,37,-123,81}), StrVault.d(44693, new byte[]{-8,-35,104,-17,-12,52,-109,117,120,72,75,-75,-52,-74,-4,-93,71,1,16,21,-104,-114,-42,-30,75,47,-62,-5,-40,-23,-91})},
            {StrVault.d(48290, new byte[]{97,-125,-103,109,0,-101}), StrVault.d(51887, new byte[]{21,-90,13,120,2,26,-25,-54,-122,-45,99,98,-70,106,107})},
            {StrVault.d(55484, new byte[]{101,-73,-85,-113,125,106}), StrVault.d(59081, new byte[]{-125,-126,125,24,-109,-40,-101,64,-105,55,-41,89,-43,-74,98,88,-122,-22,73})},
            {StrVault.d(4678, new byte[]{119,29,37,-109,-31,58}), StrVault.d(8275, new byte[]{-73,-79,22,50,57,-12,70,-116,-76,-127,-76,74,-11,109,-83,-29,-74,34,109,-86,127})},
            {StrVault.d(11872, new byte[]{79,-123,-9,-124,50,110}), StrVault.d(15469, new byte[]{20,-57,-124,-31,-101,29,78,-28,-21,-61,17,-112,5,-25,98})}
    };

    static final String[][] RAM_KEYS = new String[][]{
            {StrVault.d(19066, new byte[]{-76,-97,85,81,-95,4}), StrVault.d(22663, new byte[]{104,-12,-126,-51,-82,-25,58,-1,23,110,115,113,-93,-80,127,-14,19,-28,-32,-51,-58,113,96,62})},
            {StrVault.d(26260, new byte[]{-62,-73,-78,70,-84,-56}), StrVault.d(29857, new byte[]{118,90,51,-62,-107,27,-116,106,-90,-62,-127,123,-54,-48,-109,-100,61,-25,117})}
    };

    static final String[][] TOUCH_KEYS = new String[][]{
            {StrVault.d(33454, new byte[]{-57,15,127,-5,7,20}), StrVault.d(37051, new byte[]{-117,-17,-84,101,115,83,2,-86,78,1,8,12,4})},
            {StrVault.d(40648, new byte[]{-52,-33,-96,-31,-91,-112}), StrVault.d(44245, new byte[]{-23,54,-34,75,-94,125,68,7,108,-5,118,-57,116,-31,79,2,-110,9,-34,48,-58,76,-13,-62,89,-15,-29,97,37,42,13,-44,26,9,-97})},
            {StrVault.d(47842, new byte[]{6,12,-26,16,-84,-49}), StrVault.d(51439, new byte[]{1,-26,-55,-100,37,-58,-14,-44,-26,114})},
            {StrVault.d(55036, new byte[]{46,-61,-60,92,54,59}), StrVault.d(58633, new byte[]{-37,66,93,-122,43,61,-60,125,4,54,-85,-16,-92,-98,-107,31,-90,20,-109,-60,-95})},
            {StrVault.d(4230, new byte[]{-124,90,-78,108,117,38}), StrVault.d(7827, new byte[]{31,98,-76,89,70,-36,-66,-67,23,30,124,-10,54,-72,27,-82,55,-24,32,-5,-117,108})},
            {StrVault.d(11424, new byte[]{-24,-31,-123,91,68,-14}), StrVault.d(15021, new byte[]{11,-63,-31,-10,47,16,64,64,100,-82,32,-90,15,11,106,-42,-45,-128})},
            {StrVault.d(18618, new byte[]{-107,-70,6,-108,-39,61}), StrVault.d(22215, new byte[]{-37,113,31,-55,-83,47,86,45,94,-121,-41,-24,44,-58,70,-98,0,-72,-73})},
            {StrVault.d(25812, new byte[]{-18,-106,-1,-45,89,25}), StrVault.d(29409, new byte[]{-121,-48,-59,-79,-102,58,87,32,49,45,81,-53,56,45,-18,21,-23,-48,49,-114,13})},
            {StrVault.d(33006, new byte[]{-44,-49,-95,-127,-104,-40}), StrVault.d(36603, new byte[]{-33,-57,110,-26,4,76,60,113,62,-26,-126,36,29,107,62,-46,-59,-1,109,48})},
            {StrVault.d(40200, new byte[]{-55,-77,-111,-50,-11,84}), StrVault.d(43797, new byte[]{-43,-117,-50,-116,-1,-12,-121,-26,-125,-36,16,111,-36,-7,20,58,-121,-124,109,-25})},
            {StrVault.d(47394, new byte[]{6,-52,71,126,21,107}), StrVault.d(50991, new byte[]{38,-34,-104,14,42,105,-92,-61,55,18,87,-57,-94,-59,-30,-61,-80,-104,-70})},
            {StrVault.d(54588, new byte[]{46,-125,-59,70,-103,-33}), StrVault.d(58185, new byte[]{-116,-54,-57,-92,4,81,-20,-26,69,-91,-123,-78,101,-78,-112,23,-14,-114,110})},
            {StrVault.d(3782, new byte[]{124,34,-20,-70,116,34}), StrVault.d(7379, new byte[]{41,-118,-45,-95,4,-27,42,31,-48,-109,67,-55,104,-15,36,98,35,-127,-98,-82,-59,121,-103,-33})},
            {StrVault.d(10976, new byte[]{32,-83,46,24,72,94}), StrVault.d(14573, new byte[]{36,4,-15,21,-116,-58,-47,95,71,4,-69,-50,86,-46,-52,71,-31})},
            {StrVault.d(18170, new byte[]{-102,-110,72,74,-40,1}), StrVault.d(21767, new byte[]{115,79,85,-128,57,107,42,93,-69,37,18,-41,49,-100,60,-39,-38})},
            {StrVault.d(25364, new byte[]{-69,46,88,-75,37,21}), StrVault.d(28961, new byte[]{127,-25,-105,-67,-42,-77,115,-89,-89,-38,26,97,-15,111,35,-91,40,36,107,-83})},
            {StrVault.d(32558, new byte[]{92,119,-106,28,108,-76}), StrVault.d(36155, new byte[]{-20,2,25,8,29,48,89,-64,-40,50,46,-123,-45,81,15,-56,89,-52,-11,-70,13,-23,116})},
            {StrVault.d(39752, new byte[]{98,119,-17,101,-85,96}), StrVault.d(43349, new byte[]{-67,25,32,32,112,40,68,111,-101,-8,-67,-93,-52,-128,97,23,2,-1,72,-33,-50,-27,-101,-102,40,102,-81,79,-11,116,-99,76,39,97,14})},
            {StrVault.d(46946, new byte[]{27,0,-20,65,105,-121}), StrVault.d(50543, new byte[]{88,-18,22,-121,125,-107,-100,27,34,28,-68,32,82,19,-57,30,14,12,62,74,-84,-114,7,-31,15})},
            {StrVault.d(54140, new byte[]{-5,-9,-85,-99,71,51}), StrVault.d(57737, new byte[]{-116,10,14,-62,-83,-51,34,124,15,-3,52,91,67,80,59,-99,112,51,80,-50})},
            {StrVault.d(61334, new byte[]{2,-3,-105,105,-109,127}), StrVault.d(6931, new byte[]{-126,1,42,-16,-65,113,68,-98,51,-61,10,-98,-117,-105,-39,112,-87,83,123})},
            {StrVault.d(10528, new byte[]{-67,109,-113,-97,-95,-6}), StrVault.d(14125, new byte[]{88,-78,-99,-57,2,96,-103,-93,-7,-106,-71,-87,-120,40,60,27,80})},
            {StrVault.d(17722, new byte[]{-102,-53,-103,-91,80,69}), StrVault.d(21319, new byte[]{88,58,-108,50,-82,31,-105,-10,30,15,-69,-89,112,126,16,-102,-12,-71,-100,-51,-59,-20})},
            {StrVault.d(24916, new byte[]{-100,-118,-58,-22,13,-102}), StrVault.d(28513, new byte[]{32,111,70,115,-25,103,1,-15,43,76,95,-119,-114,-96,-4,-1,-68,73,-14,-20,-110,55})},
            {StrVault.d(32110, new byte[]{81,-73,-57,-30,69,101}), StrVault.d(35707, new byte[]{-89,32,-85,62,-107,95,40,-77,-84,-31,-85,57,-22,-10,7,-47,28,41,77,-98,-62,25,-47,-92})},
            {StrVault.d(39304, new byte[]{111,-73,40,-8,48,1}), StrVault.d(42901, new byte[]{-83,68,71,-94,67,15,-85,62,-114,-76,20,82,127,-42,-108})},
            {StrVault.d(46498, new byte[]{-120,36,94,42,47,0}), StrVault.d(50095, new byte[]{-104,80,118,-34,-56,34,34,-29,-104,-9,26,86,27,-98,91,-96,82,11,-3,-60,94,25,-36,90})},
            {StrVault.d(53692, new byte[]{60,60,12,-56,92,103}), StrVault.d(57289, new byte[]{-43,121,91,106,121,-65,61,-110,-50,-114,29,98,-103,-58,-37,-126,-22,-99,-48,-71,-1,-121})},
            {StrVault.d(60886, new byte[]{-53,116,-56,-67,96,86}), StrVault.d(6483, new byte[]{-107,-7,78,123,-122,-90,115,-48,47,94,-22,-69,87,-99,96,-49,-89,-125,-16,-16,-3,32})},
            {StrVault.d(10080, new byte[]{-102,3,-12,-29,65,126}), StrVault.d(13677, new byte[]{98,45,11,-24,29,116,14,-78,-118,31,-75,-99,-110,118,51,-73,-4,-92,98,56,-7,73,114,79,-85,56})},
            {StrVault.d(17274, new byte[]{19,2,50,98,24,115}), StrVault.d(20871, new byte[]{-63,-121,107,-58,-49,-107,-91,-66,54,-83,-2,-57,-81,100,-42,91,76,73,-48,-124,-72,-35,71})},
            {StrVault.d(24468, new byte[]{-91,122,123,-109,-49,-117}), StrVault.d(28065, new byte[]{1,-108,-114,-16,-90,103,-45,-24,-84,-123,38,-60,15,20,78,-21,62,54,2,-128,-93,103,-27,-73})},
            {StrVault.d(31662, new byte[]{-118,-23,-96,114,10,-28}), StrVault.d(35259, new byte[]{-114,96,89,-41,80,-101,-124,39,-21,-117,-104,4,-20,-108,-17,93,-38,-38,-43,-87})}
    };

    private OemSettingsSnapshotLib() {}

    static void clearKeys(Context ctx, String[][] pairs) {
        if (ctx == null || pairs == null || pairs.length == 0) return;
        synchronized (SNAP_LOCK) {
            try {
                SharedPreferences.Editor ed = ctx.getApplicationContext()
                        .getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                        .edit();
                for (String[] pair : pairs) {
                    if (pair == null || pair.length < 2) continue;
                    ed.remove(prefKey(pair[0], pair[1]));
                }
                ed.apply();
            } catch (Throwable ignored) {}
        }
    }

    private static String prefKey(String ns, String key) {
        return StrVault.d(38856, new byte[]{-101,55,-73,-119,2}) + ns + StrVault.m(309878604, new byte[]{109}) + key;
    }

    private static String shQuoteSafe(String s) {
        if (s == null) return StrVault.d(42453, new byte[]{104,78});
        return StrVault.m(1893001446, new byte[]{61}) + s.replace(StrVault.k(902970148, 1102715148, new byte[]{25}), StrVault.d(46050, new byte[]{57,-102,99,71,5})) + StrVault.m(1292354002, new byte[]{3});
    }

    /**
     * Captures factory values for any keys in `pairs` that have not yet been snapshotted.
     * Runs in a single batched Shizuku shell command for minimal overhead.
     */
    static void captureMissingFactoryValues(Context ctx, String[][] pairs) {
        if (ctx == null || pairs == null || pairs.length == 0) return;
        if (!ShizukuManager.isPermissionGranted()) return;

        synchronized (SNAP_LOCK) {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            List<String[]> missing = new ArrayList<>();
            for (String[] pair : pairs) {
                if (pair == null || pair.length < 2) continue;
                if (!sp.contains(prefKey(pair[0], pair[1]))) {
                    missing.add(pair);
                }
            }
            if (missing.isEmpty()) return;

            StringBuilder cmd = new StringBuilder();
            for (String[] pair : missing) {
                cmd.append(StrVault.d(49647, new byte[]{46,87,-11,-62,-73,27,122,23,13,-43,124,-128,-30,-84,45,70,-108})).append(pair[0]).append(StrVault.m(1510680936, new byte[]{85})).append(pair[1]).append(StrVault.d(53244, new byte[]{122,-89,12,1,-83,52,30,3,-99,93,-117,-38,112,55,-25,-107,-27,27,-99,-99,53,-23,51,-80,-124,-76,-127}));
                cmd.append(StrVault.d(56841, new byte[]{-86,28,-76,-50,114,113,71,79,-19,126})).append(pair[0]).append(StrVault.k(516527510, 552836156, new byte[]{97})).append(pair[1]).append(StrVault.d(60438, new byte[]{-92,102,-119,105,-30,69,9,41,-57,27,-56,-18,-89}));
            }
            String out = ShizukuManager.execCommandOutput(cmd.toString());
            if (out == null || out.isEmpty()) return;

            SharedPreferences.Editor ed = sp.edit();
            int saved = 0;
            String[] lines = out.split(StrVault.m(1939189531, new byte[]{58}));
            for (String rawLine : lines) {
                String line = rawLine.trim();
                if (!line.startsWith(StrVault.d(6035, new byte[]{-47,-32}))) continue;
                String[] parts = line.split(StrVault.d(9632, new byte[]{84,-109}), 4);
                if (parts.length < 4) continue;
                String ns = parts[1].trim();
                String key = parts[2].trim();
                String val = parts[3].trim();
                String pk = prefKey(ns, key);
                if (!sp.contains(pk)) {
                    if (val.isEmpty() || StrVault.d(13229, new byte[]{76,-54,108,-96}).equalsIgnoreCase(val)) {
                        ed.putString(pk, NULL_SENTINEL);
                    } else {
                        ed.putString(pk, val);
                    }
                    saved++;
                }
            }
            if (saved > 0) ed.commit();
        }
    }

    /**
     * Builds a shell command that restores every snapshotted key in `pairs` back to its exact
     * pre-modification factory value (or deletes it if it did not exist originally).
     * Returns empty string if no snapshots exist for the given group.
     */
    static String buildExactRestoreShellCmd(Context ctx, String[][] pairs) {
        if (ctx == null || pairs == null || pairs.length == 0) return "";
        synchronized (SNAP_LOCK) {
            SharedPreferences sp = ctx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
            StringBuilder sb = new StringBuilder();
            for (String[] pair : pairs) {
                if (pair == null || pair.length < 2) continue;
                String pk = prefKey(pair[0], pair[1]);
                if (!sp.contains(pk)) continue;
                String orig = sp.getString(pk, NULL_SENTINEL);
                if (("window_animation_scale".equals(pair[1]) || "transition_animation_scale".equals(pair[1]) || "animator_duration_scale".equals(pair[1]))
                        && ("0".equals(orig) || "0.0".equals(orig) || "0.00".equals(orig))) {
                    orig = "1.0";
                }
                if (orig == null || NULL_SENTINEL.equals(orig) || orig.isEmpty() || StrVault.d(16826, new byte[]{-59,-25,-64,-50}).equalsIgnoreCase(orig)) {
                    sb.append(StrVault.d(20423, new byte[]{66,36,80,60,78,111,48,-107,62,13,92,-2,114,-40,-91,114})).append(pair[0]).append(StrVault.m(595438549, new byte[]{23})).append(pair[1]).append(StrVault.d(24020, new byte[]{122,-80,-15,15,125,-70,26,121,119,-1,89,-98,31,-106}));
                } else {
                    sb.append(StrVault.d(27617, new byte[]{-86,73,18,83,105,71,22,103,10,127,-4,-40,-32})).append(pair[0]).append(StrVault.k(1216547900, 441824959, new byte[]{-26})).append(pair[1]).append(StrVault.m(998732346, new byte[]{81}))
                            .append(shQuoteSafe(orig)).append(StrVault.d(31214, new byte[]{-64,115,-81,-27,114,125,-11,68,37,29,18,25,87,29}));
                }
            }
            return sb.toString();
        }
    }
}
