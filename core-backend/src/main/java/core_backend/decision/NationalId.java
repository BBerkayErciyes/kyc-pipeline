package core_backend.decision;

/** Check-digit rules of the 11-digit Turkish national ID number. */
final class NationalId {

    private NationalId() {
    }

    static boolean isValid(String number) {
        if (!number.matches("[1-9][0-9]{10}")) {
            return false;
        }
        int[] digits = number.chars().map(c -> c - '0').toArray();
        int odd = digits[0] + digits[2] + digits[4] + digits[6] + digits[8];
        int even = digits[1] + digits[3] + digits[5] + digits[7];
        int tenth = Math.floorMod(odd * 7 - even, 10);
        int eleventh = (odd + even + tenth) % 10;
        return digits[9] == tenth && digits[10] == eleventh;
    }
}
