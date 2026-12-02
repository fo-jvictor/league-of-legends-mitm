package org.example.ui;

import org.example.proxy.MatchReplaceRule;

import javax.swing.*;
import java.awt.*;

/** Modal form to create or edit a {@link MatchReplaceRule}. Returns null on cancel. */
final class MatchReplaceRuleDialog {

    private MatchReplaceRuleDialog() {
    }

    static MatchReplaceRule show(Component parent, MatchReplaceRule existing) {
        JComboBox<MatchReplaceRule.Target> targetBox = new JComboBox<>(MatchReplaceRule.Target.values());
        JTextField hostField = new JTextField(20);
        JTextField matchField = new JTextField(24);
        JTextField replaceField = new JTextField(24);
        JCheckBox regexBox = new JCheckBox("Match é regex (permite grupos $1, $2… na substituição)");
        JCheckBox enabledBox = new JCheckBox("Ativa", true);

        regexBox.setOpaque(false);
        enabledBox.setOpaque(false);

        if (existing != null) {
            targetBox.setSelectedItem(existing.getTarget());
            hostField.setText(existing.getHost());
            matchField.setText(existing.getA());
            replaceField.setText(existing.getB());
            regexBox.setSelected(existing.isRegex());
            enabledBox.setSelected(existing.isEnabled());
        }

        JLabel matchLabel = new JLabel();
        JLabel replaceLabel = new JLabel();
        JLabel hint = new JLabel();
        hint.setForeground(Theme.TEXT_MUTED);
        hint.setFont(new Font("SansSerif", Font.PLAIN, 11));

        Runnable syncLabels = () -> {
            MatchReplaceRule.Target target = (MatchReplaceRule.Target) targetBox.getSelectedItem();
            boolean header = target != null && target.isHeader();
            matchLabel.setText(header ? "Nome do header:" : "Match:");
            replaceLabel.setText(header ? "Valor (vazio = remover):" : "Replace:");
            regexBox.setEnabled(!header);
            hint.setText(header
                    ? "Header: define o valor do header; deixe o valor vazio para remover o header."
                    : "URL/Body: substitui todas as ocorrências de Match por Replace.");
        };
        targetBox.addActionListener(e -> syncLabels.run());
        syncLabels.run();

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 4, 4, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.HORIZONTAL;

        int y = 0;
        addRow(form, gbc, y++, new JLabel("Alvo:"), targetBox);
        addRow(form, gbc, y++, new JLabel("Host (substring, vazio = todos):"), hostField);
        addRow(form, gbc, y++, matchLabel, matchField);
        addRow(form, gbc, y++, replaceLabel, replaceField);

        gbc.gridx = 1; gbc.gridy = y++;
        form.add(regexBox, gbc);
        gbc.gridy = y++;
        form.add(enabledBox, gbc);
        gbc.gridy = y;
        form.add(hint, gbc);

        while (true) {
            int result = JOptionPane.showConfirmDialog(parent, form,
                    existing == null ? "Nova regra Match & Replace" : "Editar regra",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return null;
            }

            MatchReplaceRule.Target target = (MatchReplaceRule.Target) targetBox.getSelectedItem();
            String match = matchField.getText();
            String replace = replaceField.getText();
            boolean regex = regexBox.isSelected() && target != null && !target.isHeader();

            if (match.isBlank()) {
                JOptionPane.showMessageDialog(parent,
                        target != null && target.isHeader() ? "Informe o nome do header." : "Informe o texto de Match.",
                        "Campo obrigatório", JOptionPane.WARNING_MESSAGE);
                continue;
            }
            if (regex) {
                String error = MatchReplaceRule.validateRegex(match);
                if (error != null) {
                    JOptionPane.showMessageDialog(parent, "Regex inválida:\n" + error,
                            "Regex inválida", JOptionPane.ERROR_MESSAGE);
                    continue;
                }
            }
            return new MatchReplaceRule(target, hostField.getText(), match, replace, regex, enabledBox.isSelected());
        }
    }

    private static void addRow(JPanel form, GridBagConstraints gbc, int y, JComponent label, JComponent field) {
        gbc.gridx = 0; gbc.gridy = y; gbc.weightx = 0;
        form.add(label, gbc);
        gbc.gridx = 1; gbc.weightx = 1;
        form.add(field, gbc);
    }
}
