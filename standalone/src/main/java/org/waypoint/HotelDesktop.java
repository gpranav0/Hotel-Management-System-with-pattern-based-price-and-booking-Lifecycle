package org.waypoint;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import org.waypoint.Hotel.RatePlan;
import org.waypoint.Hotel.Role;
import org.waypoint.Hotel.Service;
import org.waypoint.Hotel.Stay;
import org.waypoint.Hotel.Type;

final class HotelDesktop {
    private static final Role DESK = Role.RECEPTIONIST;
    private static final Color INK = new Color(0x142B2D);
    private static final Color PAPER = new Color(0xF5F3ED);
    private static final Color TEAL = new Color(0xB8DBCD);

    private final Hotel hotel;
    private final HotelStore store;
    private final Clock clock;
    private final JFrame frame = new JFrame("Hotel Management");
    private final JLabel status = new JLabel("Ready");
    private final JLabel summary = new JLabel();
    private final Grid rooms = new Grid("Room", "Type", "Status");
    private final Grid guests = new Grid("Name", "Email");
    private final Grid reservations = new Grid("Reservation", "Guest", "Room", "Arrival",
            "Departure", "Status", "Paid", "Balance");
    private final Grid cleaning = new Grid("Room", "Status");
    private final JTextArea audit = new JTextArea();

    static void launch(Path file, Clock clock) throws IOException {
        if (GraphicsEnvironment.isHeadless()) {
            throw new IOException("Desktop mode requires a graphical session. Use --interactive for the console.");
        }
        HotelStore store = new HotelStore(file);
        Hotel hotel;
        try {
            hotel = store.load(clock);
        } catch (IOException failure) {
            try {
                store.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
        SwingUtilities.invokeLater(() -> new HotelDesktop(hotel, store, clock).show());
    }

    private HotelDesktop(Hotel hotel, HotelStore store, Clock clock) {
        this.hotel = hotel;
        this.store = store;
        this.clock = clock;
    }

    private void show() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(PAPER);
        root.add(header(), BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setBorder(BorderFactory.createEmptyBorder(12, 18, 8, 18));
        tabs.addTab("Rooms", page(rooms.scroll(), button("Find available rooms", this::findRooms),
                button("Price quote", this::quote), button("Block for maintenance", this::blockRoom)));
        tabs.addTab("Reservations", page(reservations.scroll(), button("Hold a room", this::hold),
                button("Record payment", this::pay), button("Check in", this::checkIn),
                button("Check out", this::checkOut), button("More actions", this::reservationMenu)));
        tabs.addTab("Guests", page(guests.scroll(), button("Register guest", this::register),
                button("Join waitlist", this::waitlist)));
        tabs.addTab("Housekeeping", page(cleaning.scroll(), button("Start cleaning", () -> clean(false)),
                button("Complete cleaning", () -> clean(true))));
        audit.setEditable(false);
        audit.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        tabs.addTab("Reports & audit", page(new JScrollPane(audit), button("Occupancy and payments", this::report)));
        root.add(tabs, BorderLayout.CENTER);

        status.setBorder(BorderFactory.createEmptyBorder(8, 23, 14, 23));
        status.setForeground(INK);
        root.add(status, BorderLayout.SOUTH);
        frame.setContentPane(root);
        frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                try {
                    store.close();
                } catch (IOException failure) {
                    JOptionPane.showMessageDialog(null, failure.getMessage(),
                            "Could not close hotel storage", JOptionPane.ERROR_MESSAGE);
                }
            }
        });
        frame.setMinimumSize(new Dimension(880, 500));
        frame.setSize(1080, 660);
        frame.setLocationRelativeTo(null);
        refresh();
        frame.setVisible(true);
    }

    private JPanel header() {
        JPanel panel = new JPanel(new BorderLayout(16, 4));
        panel.setBackground(INK);
        panel.setBorder(BorderFactory.createEmptyBorder(20, 23, 20, 23));
        JLabel title = new JLabel("Hotel Management");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 28f));
        title.setForeground(Color.WHITE);
        summary.setForeground(TEAL);
        panel.add(title, BorderLayout.WEST);
        panel.add(summary, BorderLayout.EAST);
        return panel;
    }

    private JPanel page(JComponent content, JButton... actions) {
        JPanel page = new JPanel(new BorderLayout(0, 9));
        page.setBackground(PAPER);
        page.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 3));
        toolbar.setOpaque(false);
        for (JButton action : actions) {
            toolbar.add(action);
        }
        page.add(toolbar, BorderLayout.NORTH);
        page.add(content, BorderLayout.CENTER);
        return page;
    }

    private JButton button(String label, Runnable action) {
        JButton button = new JButton(label);
        button.addActionListener(event -> action.run());
        return button;
    }

    private void refresh() {
        List<Hotel.Room> inventory = hotel.roomList();
        List<Hotel.Guest> guestList = hotel.guestList();
        List<Hotel.Reservation> bookings = hotel.reservationList();
        String selectedReservation = reservations.selectedId();
        rooms.clear();
        for (Hotel.Room room : inventory) {
            rooms.add(room.number(), label(room.type()), label(hotel.roomStatus(room.number())));
        }
        guests.clear();
        for (Hotel.Guest guest : guestList) {
            guests.add(guest.name(), guest.email());
        }
        reservations.clear();
        for (Hotel.Reservation booking : bookings) {
            reservations.add(booking.id(), booking.guest(), booking.room(), booking.stay().arrival(),
                    booking.stay().departure(), label(booking.status()), money(booking.paid()), money(booking.balance()));
        }
        reservations.selectId(selectedReservation);
        cleaning.clear();
        for (int room : hotel.housekeeping(Role.HOUSEKEEPER)) {
            cleaning.add(room, label(hotel.roomStatus(room)));
        }
        audit.setText(String.join("\n", hotel.audit(Role.MANAGER)));
        audit.setCaretPosition(audit.getDocument().getLength());
        summary.setText("%d rooms    /    %d guests    /    %d reservations"
                .formatted(inventory.size(), guestList.size(), bookings.size()));
    }

    private void register() {
        Form form = new Form();
        JTextField name = form.text("Full name", "");
        JTextField email = form.text("Email", "");
        submit("Register guest", form, () -> "Registered " + hotel.register(DESK, text(email), text(name)).name() + ".");
    }

    private void findRooms() {
        Form form = new Form();
        JComboBox<Type> type = form.choice("Room type", Type.values());
        Dates dates = dates(form);
        JTextField occupants = form.text("Guests", "1");
        submit("Find available rooms", form, () -> {
            List<Hotel.Room> available = hotel.available(selected(type), dates.stay(), integer(occupants));
            if (available.isEmpty()) {
                return "No compatible rooms are available for these dates.";
            }
            return available.stream().map(room -> room.number() + "  " + label(room.type()))
                    .reduce((first, next) -> first + "\n" + next).orElseThrow();
        }, true);
    }

    private void quote() {
        Form form = new Form();
        JComboBox<Type> type = form.choice("Room type", Type.values());
        Dates dates = dates(form);
        JTextField occupants = form.text("Guests", "1");
        JTextField coupon = form.text("Coupon (optional)", "");
        submit("Price quote", form, () -> quoteText(hotel.quote(selected(type), dates.stay(),
                integer(occupants), text(coupon))), true);
    }

    private void hold() {
        Form form = new Form();
        var email = guestChoice(form);
        if (email.getItemCount() == 0) {
            message("Register a guest before holding a room.");
            return;
        }
        JComboBox<Type> type = form.choice("Room type", Type.values());
        Dates dates = dates(form);
        JTextField occupants = form.text("Guests", "1");
        JComboBox<RatePlan> ratePlan = form.choice("Rate plan", RatePlan.values());
        JTextField coupon = form.text("Coupon (optional)", "");
        submit("Hold a room", form, () -> {
            Hotel.Reservation booking = hotel.hold(DESK, key(), selected(email), selected(type), dates.stay(),
                    integer(occupants), selected(ratePlan), text(coupon));
            return "Reservation #%d · Room %d\nHeld for 10 minutes. Deposit required to confirm.\n\n%s"
                    .formatted(booking.id(), booking.room(), quoteText(booking.quote()));
        }, true);
    }

    private void pay() {
        Form form = new Form();
        JTextField id = reservationField(form);
        String amount = hotel.reservationList().stream().filter(booking -> Integer.toString(booking.id()).equals(text(id)))
                .findFirst().map(booking -> BigDecimal.valueOf(booking.status() == Hotel.Status.HELD
                        ? booking.quote().deposit() : booking.balance(), 2).toPlainString()).orElse("");
        JTextField parts = form.text("Amount in INR (comma-separated for split payment)", amount);
        submit("Record simulated payment", form, () -> {
            List<Long> amounts = Arrays.stream(text(parts).split(",", -1)).map(String::strip)
                    .map(part -> new BigDecimal(part).movePointRight(2).longValueExact()).toList();
            Hotel.Reservation booking = hotel.pay(DESK, integer(id), key(), amounts);
            return "Payment recorded. " + label(booking.status()) + " · Balance " + money(booking.balance());
        });
    }

    private void checkIn() {
        Form form = new Form();
        JTextField id = reservationField(form);
        submit("Check in", form, () -> "Checked in to room " + hotel.checkIn(DESK, integer(id)).room() + ".");
    }

    private void checkOut() {
        Form form = new Form();
        JTextField id = reservationField(form);
        submit("Check out", form, () -> {
            Hotel.Invoice invoice = hotel.checkOut(DESK, integer(id));
            return """
                    Invoice for reservation #%d
                    Lodging    %s
                    Tax        %s
                    Services   %s
                    Total      %s

                    Room added to the cleaning queue."""
                    .formatted(invoice.reservation(), money(invoice.lodging()), money(invoice.tax()),
                            money(invoice.services()), money(invoice.total()));
        }, true);
    }

    private void reservationMenu() {
        String[] actions = {"Change dates", "Cancel reservation", "Add room service", "Leave a review"};
        int choice = JOptionPane.showOptionDialog(frame, "Choose a reservation action.", "Reservation actions",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, actions, actions[0]);
        switch (choice) {
            case 0 -> move();
            case 1 -> cancel();
            case 2 -> orderService();
            case 3 -> review();
            default -> { }
        }
    }

    private void move() {
        Form form = new Form();
        JTextField id = reservationField(form);
        Dates dates = dates(form);
        submit("Change reservation dates", form, () -> {
            Hotel.Reservation booking = hotel.reschedule(DESK, integer(id), dates.stay());
            return "Dates changed. Room " + booking.room() + " · Balance " + money(booking.balance());
        });
    }

    private void cancel() {
        Form form = new Form();
        JTextField id = reservationField(form);
        submit("Confirm reservation cancellation", form,
                () -> "Reservation cancelled. Refund " + money(hotel.cancel(DESK, integer(id))));
    }

    private void orderService() {
        Form form = new Form();
        JTextField id = reservationField(form);
        JComboBox<Service> service = form.choice("Service", Service.values());
        JTextField quantity = form.text("Quantity", "1");
        submit("Add room service", form, () -> {
            hotel.orderService(DESK, integer(id), selected(service), integer(quantity));
            return "Service added to the bill.";
        });
    }

    private void review() {
        Form form = new Form();
        JTextField id = reservationField(form);
        JTextField email = form.text("Guest email", "");
        JTextField rating = form.text("Rating (1–5)", "5");
        JTextField comment = form.text("Comment", "");
        submit("Leave a review", form, () -> {
            hotel.review(integer(id), text(email), integer(rating), text(comment));
            return "Review saved.";
        });
    }

    private void blockRoom() {
        Form form = new Form();
        JTextField room = form.text("Room", rooms.selectedId());
        Dates dates = dates(form);
        submit("Block room for maintenance", form, () -> {
            hotel.blockRoom(Role.MANAGER, integer(room), dates.stay());
            return "Maintenance block added.";
        });
    }

    private void waitlist() {
        Form form = new Form();
        var email = guestChoice(form);
        if (email.getItemCount() == 0) {
            message("Register a guest before joining the waitlist.");
            return;
        }
        JComboBox<Type> type = form.choice("Room type", Type.values());
        Dates dates = dates(form);
        JTextField occupants = form.text("Guests", "1");
        submit("Join waitlist", form, () -> {
            hotel.joinWaitlist(selected(email), selected(type), dates.stay(), integer(occupants));
            return "Guest added to the waitlist.";
        });
    }

    private void clean(boolean complete) {
        Form form = new Form();
        JTextField room = form.text("Room", cleaning.selectedId());
        submit(complete ? "Complete cleaning" : "Start cleaning", form, () -> {
            hotel.clean(Role.HOUSEKEEPER, integer(room), complete);
            return complete ? "Cleaning complete. Room available." : "Cleaning started.";
        });
    }

    private void report() {
        Form form = new Form();
        Dates dates = dates(form);
        submit("Occupancy and payments", form, () -> {
            Hotel.Report report = hotel.report(Role.MANAGER, dates.stay());
            return "Booked room-nights: %d%nAvailable room-nights: %d%nNet payments: %s"
                    .formatted(report.roomNights(), report.availableNights(), money(report.netPayments()));
        }, true);
    }

    private void submit(String title, Form form, Supplier<String> action) {
        submit(title, form, action, false);
    }

    private void submit(String title, Form form, Supplier<String> action, boolean showResult) {
        while (JOptionPane.showConfirmDialog(frame, form, title, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            String result;
            try {
                result = action.get();
                refresh();
            } catch (DateTimeException | IllegalArgumentException | ArithmeticException failure) {
                error("Check the details", failure.getMessage());
                continue;
            }
            try {
                store.save(hotel);
            } catch (IOException failure) {
                error("Could not save", "The desktop session will close. " + failure.getMessage());
                frame.dispose();
                return;
            }
            status.setText(showResult ? title + " completed." : result);
            if (showResult) {
                message(result);
            }
            return;
        }
    }

    private void message(String value) {
        JTextArea details = new JTextArea(value, Math.min(14, value.split("\n").length + 1), 40);
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setCaretPosition(0);
        JOptionPane.showMessageDialog(frame, new JScrollPane(details), "Hotel Management",
                JOptionPane.INFORMATION_MESSAGE);
    }

    private void error(String title, String message) {
        JOptionPane.showMessageDialog(frame, message, title, JOptionPane.ERROR_MESSAGE);
    }

    private Dates dates(Form form) {
        LocalDate today = LocalDate.now(clock);
        return new Dates(form.text("Arrival (YYYY-MM-DD)", today.toString()),
                form.text("Departure (YYYY-MM-DD)", today.plusDays(1).toString()));
    }

    private JTextField reservationField(Form form) {
        return form.text("Reservation number", reservations.selectedId());
    }

    private JComboBox<String> guestChoice(Form form) {
        return form.choice("Guest", hotel.guestList().stream().map(Hotel.Guest::email).toArray(String[]::new));
    }

    private static String quoteText(Hotel.Quote quote) {
        return "Lodging: %s%nDiscount: %s%nTax: %s%nTotal: %s%nDeposit: %s".formatted(
                money(quote.lodging()), money(quote.discount()), money(quote.tax()),
                money(quote.total()), money(quote.deposit()));
    }

    private static String text(JTextField field) {
        return field.getText().strip();
    }

    private static int integer(JTextField field) {
        return Integer.parseInt(text(field));
    }

    private static <T> T selected(JComboBox<T> field) {
        return field.getItemAt(field.getSelectedIndex());
    }

    private static String money(long paise) {
        return "INR " + BigDecimal.valueOf(paise, 2).toPlainString();
    }

    private static String label(Enum<?> value) {
        String text = value.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    private static String key() {
        return UUID.randomUUID().toString();
    }

    private record Dates(JTextField arrival, JTextField departure) {
        Stay stay() {
            return new Stay(LocalDate.parse(text(arrival)), LocalDate.parse(text(departure)));
        }
    }

    private static final class Form extends JPanel {
        Form() {
            super(new GridLayout(0, 1, 0, 5));
            setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        }

        JTextField text(String label, String value) {
            return field(label, new JTextField(value, 32));
        }

        <T> JComboBox<T> choice(String label, T[] values) {
            return field(label, new JComboBox<>(values));
        }

        private <T extends JComponent> T field(String label, T field) {
            JLabel caption = new JLabel(label);
            caption.setLabelFor(field);
            add(caption);
            add(field);
            return field;
        }
    }

    private static final class Grid {
        private final DefaultTableModel model;
        private final JTable table;

        Grid(String... columns) {
            model = new DefaultTableModel(columns, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };
            table = new JTable(model);
            table.setAutoCreateRowSorter(true);
            table.setRowHeight(27);
            table.setFillsViewportHeight(true);
            table.getTableHeader().setReorderingAllowed(false);
        }

        JScrollPane scroll() {
            return new JScrollPane(table);
        }

        void clear() {
            model.setRowCount(0);
        }

        void add(Object... cells) {
            model.addRow(cells);
        }

        String selectedId() {
            int row = table.getSelectedRow();
            return row < 0 ? "" : table.getValueAt(row, 0).toString();
        }

        void selectId(String id) {
            for (int row = 0; row < table.getRowCount(); row++) {
                if (table.getValueAt(row, 0).toString().equals(id)) {
                    table.setRowSelectionInterval(row, row);
                    return;
                }
            }
        }
    }
}
