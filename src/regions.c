/* lavapipe sends full frames without shared memory. winlator has no XFIXES regions. */
unsigned xcb_xfixes_create_region(void *connection, unsigned id, unsigned count, const void *rectangles) {
    return 0;
}

unsigned xcb_xfixes_set_region(void *connection, unsigned id, unsigned count, const void *rectangles) {
    return 0;
}

unsigned xcb_xfixes_destroy_region(void *connection, unsigned id) {
    return 0;
}
