import React from 'react';
import { Box, Container } from '@mui/material';
import { Navbar } from '../components/layout/Navbar';
import { Footer } from '../components/layout/Footer';
import { ActiveTestBanner } from '../components/common/ActiveTestBanner';
import { ExamProcessingFloatingWidget } from '../components/common/ExamProcessingFloatingWidget';
import { ExamProcessingMonitorModal } from '../components/crud/ExamProcessingMonitorModal';
import { CreateTestWizardModal } from '../components/crud/CreateTestWizardModal';
import { useExamImport } from '../context/ExamImportContext';

interface MainLayoutProps {
  children: React.ReactNode;
}

export const MainLayout: React.FC<MainLayoutProps> = ({ children }) => {
  const { reviewJob, closeReviewWizard } = useExamImport();

  return (
    <Box sx={{ minHeight: '100vh', display: 'flex', flexDirection: 'column' }}>
      {/* Navbar Superior */}
      <Navbar />

      {/* Conteúdo Principal com Container Responsivo */}
      <Container maxWidth="lg" sx={{ py: 4, flexGrow: 1 }}>
        <ActiveTestBanner />
        {children}
      </Container>

      {/* Rodapé Padrão */}
      <Footer />

      {/* Menu Flutuante e Modal de Fila de Processamento */}
      <ExamProcessingFloatingWidget />
      <ExamProcessingMonitorModal />

      {/* Wizard aberto para revisar/salvar uma prova concluída na fila */}
      {reviewJob && (
        <CreateTestWizardModal
          open={Boolean(reviewJob)}
          initialJob={reviewJob}
          onClose={closeReviewWizard}
          onCreated={() => {
            closeReviewWizard();
            window.dispatchEvent(new CustomEvent('omq:test-created'));
          }}
        />
      )}
    </Box>
  );
};
