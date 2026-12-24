import React, { useEffect, useState } from 'react';
import {
  Box,
  Typography,
  Button,
  Grid,
  Paper,
  Chip,
  Stack,
  Card,
  CardContent,
} from '@mui/material';
import QuizOutlinedIcon from '@mui/icons-material/QuizOutlined';
import MenuBookOutlinedIcon from '@mui/icons-material/MenuBookOutlined';
import StyleOutlinedIcon from '@mui/icons-material/StyleOutlined';
import TimerOutlinedIcon from '@mui/icons-material/TimerOutlined';
import DrawOutlinedIcon from '@mui/icons-material/DrawOutlined';
import FolderSpecialOutlinedIcon from '@mui/icons-material/FolderSpecialOutlined';
import FileDownloadOutlinedIcon from '@mui/icons-material/FileDownloadOutlined';
import PeopleAltOutlinedIcon from '@mui/icons-material/PeopleAltOutlined';
import TrendingUpIcon from '@mui/icons-material/TrendingUp';
import ArrowForwardIcon from '@mui/icons-material/ArrowForward';
import AutoAwesomeIcon from '@mui/icons-material/AutoAwesome';
import PsychologyOutlinedIcon from '@mui/icons-material/PsychologyOutlined';
import LayersOutlinedIcon from '@mui/icons-material/LayersOutlined';
import { useNavigate } from 'react-router-dom';
import { getPlatformSummary } from '../services/api';
import { PlatformSummary } from '../types';
import { AnimatedCounter } from '../components/landing/AnimatedCounter';
import { PALETTE_COLORS } from '../theme/theme';
import { useAppTheme } from '../theme/ThemeContext';
import { useAuth } from '../context/AuthContext';
import { RegisterModal } from '../components/auth/RegisterModal';

export const LandingPage: React.FC = () => {
  const navigate = useNavigate();
  const { mode } = useAppTheme();
  const isDark = mode === 'dark';
  const { user } = useAuth();

  const [stats, setStats] = useState<PlatformSummary>({
    totalQuestions: 0,
    totalTests: 0,
    totalFlashcards: 0,
    activeUsersLast5Days: 0,
    totalAttempts: 0,
    totalOrigins: 0,
    totalAreas: 0,
  });
  const [openRegister, setOpenRegister] = useState<boolean>(false);

  useEffect(() => {
    loadPlatformStats();
  }, []);

  const loadPlatformStats = async () => {
    try {
      const data = await getPlatformSummary();
      setStats(data);
    } catch (err) {
      console.warn('Erro ao carregar estatísticas da plataforma:', err);
    }
  };

  const features = [
    {
      icon: <AutoAwesomeIcon sx={{ fontSize: 32, color: PALETTE_COLORS.primary }} />,
      title: 'Mapeamento Inteligente de Provas com IA',
      description:
        'Envie o PDF da prova e do gabarito para estruturar automaticamente questões objetivas, discursivas, imagens, tabelas e textos de apoio em segundo plano, com reaproveitamento instantâneo de provas já cadastradas.',
    },
    {
      icon: <PsychologyOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.secondary }} />,
      title: 'Dicas, Revisões e Correções com IA',
      description:
        'Receba dicas curtas que guiam seu raciocínio sem revelar o gabarito, revise seus erros com explicações personalizadas e obtenha correção gramatical e contextual de questões discursivas com nota de 0 a 100.',
    },
    {
      icon: <StyleOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.primary }} />,
      title: 'Flashcards & Decks de Memorização',
      description:
        'Crie cartões de pergunta e resposta, organize em pastas temáticas, estude com repetição ativa e acompanhe estatísticas de acertos e erros.',
    },
    {
      icon: <TimerOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.secondary }} />,
      title: 'Simulados Reais com Cronômetro',
      description:
        'Pratique com contagem regressiva personalizada ou tempo livre. O sistema salva seu progresso continuamente para você não perder nenhuma resposta.',
    },
    {
      icon: <DrawOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.primary }} />,
      title: 'Lousa de Raciocínio Interativa',
      description:
        'Desenhe diagramas, resolva contas, rascunhe fórmulas e salve anotações visuais vinculadas diretamente a cada questão específica.',
    },
    {
      icon: <LayersOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.secondary }} />,
      title: 'Textos de Apoio com Marca-Texto',
      description:
        'Consulte textos motivadores e passagens longas em uma gaveta lateral rápida, com ferramentas para destacar e sublinhar trechos importantes.',
    },
    {
      icon: <FolderSpecialOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.primary }} />,
      title: 'Organização em Pastas Personalizadas',
      description:
        'Crie pastas para separar questões favoritas, provas para refazer e decks de flashcards para revisão espaçada.',
    },
    {
      icon: <FileDownloadOutlinedIcon sx={{ fontSize: 32, color: PALETTE_COLORS.secondary }} />,
      title: 'Compartilhamento & Exportação CSV',
      description:
        'Exporte tabelas completas de resultados das suas tentativas para analisar acertos, erros e alternativas marcadas no Excel ou Google Sheets.',
    },
    {
      icon: <TrendingUpIcon sx={{ fontSize: 32, color: PALETTE_COLORS.primary }} />,
      title: 'Métricas de Evolução & Histórico',
      description:
        'Acompanhe seu percentil, gráficos de desempenho por matéria e banca, frequência diária de estudos e revisão de gabarito detalhado.',
    },
  ];

  return (
    <Box sx={{ pb: 8 }}>
      {/* 1. HERO SECTION */}
      <Box
        sx={{
          py: { xs: 4, md: 7 },
          textAlign: 'center',
          position: 'relative',
        }}
      >
        {/* Badge de Destaque */}
        <Chip
          icon={<AutoAwesomeIcon sx={{ fontSize: '1rem !important', color: PALETTE_COLORS.primary }} />}
          label="Plataforma de Estudos, Simulados & Flashcards com Repetição Ativa"
          sx={{
            fontWeight: 700,
            mb: 3,
            px: 1.5,
            py: 0.75,
            height: 'auto',
            maxWidth: '100%',
            whiteSpace: 'normal',
            '& .MuiChip-label': {
              whiteSpace: 'normal',
              textAlign: 'center',
              fontSize: { xs: '0.78rem', sm: '0.875rem' },
              lineHeight: 1.3,
            },
            backgroundColor: isDark ? 'rgba(217, 183, 99, 0.12)' : 'rgba(217, 183, 99, 0.16)',
            borderColor: PALETTE_COLORS.primary,
            border: '1px solid',
            color: isDark ? PALETTE_COLORS.primary : '#8c6e1e',
          }}
        />

        <Typography
          variant="h2"
          component="h1"
          sx={{
            fontWeight: 900,
            fontSize: { xs: '1.75rem', sm: '2.75rem', md: '3.8rem' },
            letterSpacing: '-0.02em',
            lineHeight: 1.15,
            mb: 2.5,
            maxWidth: 950,
            mx: 'auto',
            wordBreak: 'break-word',
            overflowWrap: 'break-word',
          }}
        >
          Treine com foco, resolva provas reais e memorize com{' '}
          <Box component="span" sx={{ color: PALETTE_COLORS.primary }}>
            Flashcards
          </Box>
        </Typography>

        <Typography
          variant="h6"
          component="p"
          sx={{
            color: 'text.secondary',
            maxWidth: 820,
            mx: 'auto',
            mb: 4.5,
            fontWeight: 400,
            lineHeight: 1.6,
            wordBreak: 'break-word',
            overflowWrap: 'break-word',
            fontSize: { xs: '1rem', md: '1.2rem' },
          }}
        >
          O <strong>Olha Minha Questão</strong> oferece um ambiente moderno e sem distrações para resolução de questões avulsas, simulados completos com cronômetro, <strong>flashcards interativos de repetição ativa</strong>, lousa digital e relatórios detalhados de desempenho.
        </Typography>

        {/* Action Buttons */}
        <Stack
          direction={{ xs: 'column', sm: 'row' }}
          spacing={2}
          justifyContent="center"
          alignItems="center"
          sx={{ mb: 6 }}
        >
          <Button
            variant="contained"
            size="large"
            startIcon={<QuizOutlinedIcon />}
            onClick={() => navigate('/questoes')}
            sx={{
              px: 3.5,
              py: 1.4,
              fontSize: '0.98rem',
              fontWeight: 700,
              borderRadius: 1,
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1a1e24',
              '&:hover': {
                backgroundColor: '#c4a251',
              },
            }}
          >
            Explorar Questões
          </Button>

          <Button
            variant="contained"
            size="large"
            startIcon={<StyleOutlinedIcon />}
            onClick={() => navigate('/flashcards')}
            sx={{
              px: 3.5,
              py: 1.4,
              fontSize: '0.98rem',
              fontWeight: 700,
              borderRadius: 1,
              backgroundColor: PALETTE_COLORS.secondary,
              color: '#ffffff',
              '&:hover': {
                backgroundColor: '#4c92c9',
              },
            }}
          >
            Praticar Flashcards
          </Button>

          <Button
            variant="outlined"
            size="large"
            startIcon={<MenuBookOutlinedIcon />}
            onClick={() => navigate('/provas')}
            sx={{
              px: 3.5,
              py: 1.4,
              fontSize: '0.98rem',
              fontWeight: 700,
              borderRadius: 1,
              borderColor: PALETTE_COLORS.primary,
              color: isDark ? '#ffffff' : PALETTE_COLORS.primary,
              '&:hover': {
                borderColor: PALETTE_COLORS.primary,
                backgroundColor: isDark ? 'rgba(217, 183, 99, 0.1)' : 'rgba(217, 183, 99, 0.08)',
              },
            }}
          >
            Provas & Simulados
          </Button>

          {!user && (
            <Button
              variant="text"
              size="large"
              onClick={() => setOpenRegister(true)}
              sx={{
                px: 2.5,
                py: 1.5,
                fontWeight: 700,
                color: 'text.secondary',
                '&:hover': { color: 'text.primary' },
              }}
            >
              Criar Conta Grátis
            </Button>
          )}
        </Stack>
      </Box>

      {/* 2. DYNAMIC ANIMATED COUNTERS SECTION (5 Cards) */}
      <Paper
        elevation={2}
        sx={{
          p: { xs: 3, md: 4 },
          borderRadius: 1.5,
          mb: 8,
          border: '1px solid',
          borderColor: 'divider',
          bgcolor: 'background.paper',
        }}
      >
        <Box sx={{ textAlign: 'center', mb: 4 }}>
          <Typography variant="overline" sx={{ color: PALETTE_COLORS.primary, fontWeight: 800, letterSpacing: 1.5 }}>
            DADOS EM TEMPO REAL DA PLATAFORMA
          </Typography>
          <Typography variant="h5" sx={{ fontWeight: 800 }}>
            Estatísticas da Comunidade de Estudantes
          </Typography>
        </Box>

        <Grid container spacing={2.5}>
          {/* Total de Questões */}
          <Grid item xs={12} sm={6} md={2.4}>
            <Box
              sx={{
                textAlign: 'center',
                p: 2.5,
                borderRadius: 1.5,
                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.02)',
                border: '1px solid',
                borderColor: 'divider',
                height: '100%',
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'center',
                alignItems: 'center',
              }}
            >
              <Box
                sx={{
                  width: 42,
                  height: 42,
                  borderRadius: 1,
                  backgroundColor: 'rgba(217, 183, 99, 0.15)',
                  color: PALETTE_COLORS.primary,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mb: 1.5,
                }}
              >
                <QuizOutlinedIcon fontSize="medium" />
              </Box>
              <AnimatedCounter
                value={stats.totalQuestions}
                typographyProps={{
                  variant: 'h4',
                  sx: { fontWeight: 900, color: PALETTE_COLORS.primary, lineHeight: 1.1 },
                }}
              />
              <Typography variant="subtitle2" sx={{ fontWeight: 800, mt: 1, color: 'text.primary' }}>
                Questões
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary', mt: 0.5 }}>
                Categorizadas por banca e área
              </Typography>
            </Box>
          </Grid>

          {/* Provas e Concursos */}
          <Grid item xs={12} sm={6} md={2.4}>
            <Box
              sx={{
                textAlign: 'center',
                p: 2.5,
                borderRadius: 1.5,
                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.02)',
                border: '1px solid',
                borderColor: 'divider',
                height: '100%',
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'center',
                alignItems: 'center',
              }}
            >
              <Box
                sx={{
                  width: 42,
                  height: 42,
                  borderRadius: 1,
                  backgroundColor: 'rgba(90, 166, 226, 0.15)',
                  color: PALETTE_COLORS.secondary,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mb: 1.5,
                }}
              >
                <MenuBookOutlinedIcon fontSize="medium" />
              </Box>
              <AnimatedCounter
                value={stats.totalTests}
                typographyProps={{
                  variant: 'h4',
                  sx: { fontWeight: 900, color: PALETTE_COLORS.secondary, lineHeight: 1.1 },
                }}
              />
              <Typography variant="subtitle2" sx={{ fontWeight: 800, mt: 1, color: 'text.primary' }}>
                Provas & Simulados
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary', mt: 0.5 }}>
                Exames prontos para realização
              </Typography>
            </Box>
          </Grid>

          {/* Flashcards Cadastrados (NOVO) */}
          <Grid item xs={12} sm={6} md={2.4}>
            <Box
              sx={{
                textAlign: 'center',
                p: 2.5,
                borderRadius: 1.5,
                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.02)',
                border: '1px solid',
                borderColor: 'divider',
                height: '100%',
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'center',
                alignItems: 'center',
              }}
            >
              <Box
                sx={{
                  width: 42,
                  height: 42,
                  borderRadius: 1,
                  backgroundColor: 'rgba(217, 183, 99, 0.14)',
                  color: PALETTE_COLORS.primary,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mb: 1.5,
                }}
              >
                <StyleOutlinedIcon fontSize="medium" />
              </Box>
              <AnimatedCounter
                value={stats.totalFlashcards ?? 0}
                typographyProps={{
                  variant: 'h4',
                  sx: { fontWeight: 900, color: PALETTE_COLORS.primary, lineHeight: 1.1 },
                }}
              />
              <Typography variant="subtitle2" sx={{ fontWeight: 800, mt: 1, color: 'text.primary' }}>
                Flashcards
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary', mt: 0.5 }}>
                Cartões de memorização ativa
              </Typography>
            </Box>
          </Grid>

          {/* Usuários Ativos (Últimos 5 Dias) */}
          <Grid item xs={12} sm={6} md={2.4}>
            <Box
              sx={{
                textAlign: 'center',
                p: 2.5,
                borderRadius: 1.5,
                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.02)',
                border: '1px solid',
                borderColor: 'divider',
                height: '100%',
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'center',
                alignItems: 'center',
              }}
            >
              <Box
                sx={{
                  width: 42,
                  height: 42,
                  borderRadius: 1,
                  backgroundColor: 'rgba(90, 166, 226, 0.14)',
                  color: PALETTE_COLORS.secondary,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mb: 1.5,
                }}
              >
                <PeopleAltOutlinedIcon fontSize="medium" />
              </Box>
              <AnimatedCounter
                value={stats.activeUsersLast5Days}
                typographyProps={{
                  variant: 'h4',
                  sx: { fontWeight: 900, color: PALETTE_COLORS.secondary, lineHeight: 1.1 },
                }}
              />
              <Typography variant="subtitle2" sx={{ fontWeight: 800, mt: 1, color: 'text.primary' }}>
                Usuários Ativos
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary', mt: 0.5 }}>
                Estudantes nos últimos 5 dias
              </Typography>
            </Box>
          </Grid>

          {/* Total de Resoluções / Tentativas */}
          <Grid item xs={12} sm={6} md={2.4}>
            <Box
              sx={{
                textAlign: 'center',
                p: 2.5,
                borderRadius: 1.5,
                backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.02)',
                border: '1px solid',
                borderColor: 'divider',
                height: '100%',
                display: 'flex',
                flexDirection: 'column',
                justifyContent: 'center',
                alignItems: 'center',
              }}
            >
              <Box
                sx={{
                  width: 42,
                  height: 42,
                  borderRadius: 1,
                  backgroundColor: 'rgba(217, 183, 99, 0.14)',
                  color: PALETTE_COLORS.primary,
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mb: 1.5,
                }}
              >
                <TrendingUpIcon fontSize="medium" />
              </Box>
              <AnimatedCounter
                value={stats.totalAttempts}
                typographyProps={{
                  variant: 'h4',
                  sx: {
                    fontWeight: 900,
                    color: PALETTE_COLORS.primary,
                    lineHeight: 1.1,
                  },
                }}
              />
              <Typography variant="subtitle2" sx={{ fontWeight: 800, mt: 1, color: 'text.primary' }}>
                Resoluções
              </Typography>
              <Typography variant="caption" sx={{ color: 'text.secondary', mt: 0.5 }}>
                Resoluções computadas
              </Typography>
            </Box>
          </Grid>
        </Grid>
      </Paper>

      {/* 3. SOBRE A PLATAFORMA */}
      <Box sx={{ mb: 8, textAlign: 'center' }}>
        <Typography variant="overline" sx={{ color: PALETTE_COLORS.primary, fontWeight: 800, letterSpacing: 1.5 }}>
          CONHEÇA O SISTEMA
        </Typography>
        <Typography variant="h4" sx={{ fontWeight: 800, mb: 2, fontSize: { xs: '1.4rem', sm: '2rem', md: '2.125rem' }, wordBreak: 'break-word' }}>
          Desenvolvido para quem busca alta performance
        </Typography>
        <Typography
          variant="body1"
          sx={{
            color: 'text.secondary',
            maxWidth: 820,
            mx: 'auto',
            lineHeight: 1.8,
            fontSize: '1.05rem',
            wordBreak: 'break-word',
            overflowWrap: 'break-word',
          }}
        >
          O <strong>Olha Minha Questão</strong> nasceu com a missão de eliminar atritos no processo de estudo.
          Em vez de plataformas lentas e poluídas por anúncios, oferecemos uma experiência ágil, com carregamento
          instantâneo, ferramentas de anotação na própria tela, simulados que refletem o ambiente real de prova e flashcards inteligentes.
        </Typography>
      </Box>

      {/* 4. VITRINE DE FUNCIONALIDADES (FEATURE GRID) */}
      <Box sx={{ mb: 8 }}>
        <Grid container spacing={2.5}>
          {features.map((feature, idx) => (
            <Grid item xs={12} sm={6} md={4} key={idx}>
              <Card
                elevation={0}
                sx={{
                  height: '100%',
                  borderRadius: 1.5,
                  p: { xs: 0.5, sm: 1 },
                  transition: 'transform 0.2s ease, border-color 0.2s ease',
                  border: '1px solid',
                  borderColor: 'divider',
                  '&:hover': {
                    transform: 'translateY(-3px)',
                    borderColor: PALETTE_COLORS.primary,
                  },
                }}
              >
                <CardContent sx={{ p: { xs: 2, sm: 2.5 } }}>
                  <Box sx={{ mb: 2 }}>{feature.icon}</Box>
                  <Typography variant="h6" sx={{ fontWeight: 800, mb: 1.5, fontSize: { xs: '1rem', sm: '1.15rem' }, wordBreak: 'break-word', overflowWrap: 'break-word' }}>
                    {feature.title}
                  </Typography>
                  <Typography variant="body2" sx={{ color: 'text.secondary', lineHeight: 1.6, wordBreak: 'break-word', overflowWrap: 'break-word' }}>
                    {feature.description}
                  </Typography>
                </CardContent>
              </Card>
            </Grid>
          ))}
        </Grid>
      </Box>

      {/* 5. SEÇÃO DE COMO FUNCIONA (PASSO A PASSO) */}
      <Paper
        elevation={0}
        sx={{
          p: { xs: 3, md: 5 },
          borderRadius: 1.5,
          mb: 8,
          backgroundColor: isDark ? 'rgba(255, 255, 255, 0.02)' : 'rgba(0, 0, 0, 0.015)',
          border: '1px solid',
          borderColor: 'divider',
        }}
      >
        <Typography variant="overline" sx={{ color: PALETTE_COLORS.primary, fontWeight: 800, letterSpacing: 1.5, textAlign: 'center', display: 'block' }}>
          FLUXO SIMPLES E EFICIENTE
        </Typography>
        <Typography variant="h4" sx={{ fontWeight: 800, textAlign: 'center', mb: 5 }}>
          Como funciona sua rotina de estudos
        </Typography>

        <Grid container spacing={4}>
          <Grid item xs={12} md={4}>
            <Box sx={{ textAlign: 'center' }}>
              <Box
                sx={{
                  width: 52,
                  height: 52,
                  borderRadius: '50%',
                  backgroundColor: PALETTE_COLORS.primary,
                  color: '#1a1e24',
                  fontWeight: 900,
                  fontSize: '1.4rem',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mx: 'auto',
                  mb: 2,
                }}
              >
                1
              </Box>
              <Typography variant="h6" sx={{ fontWeight: 800, mb: 1 }}>
                Filtre Questões, Provas ou Flashcards
              </Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                Navegue por bancas examinadoras, áreas temáticas, provas na íntegra ou pratique decks de flashcards focados.
              </Typography>
            </Box>
          </Grid>

          <Grid item xs={12} md={4}>
            <Box sx={{ textAlign: 'center' }}>
              <Box
                sx={{
                  width: 52,
                  height: 52,
                  borderRadius: '50%',
                  backgroundColor: PALETTE_COLORS.primary,
                  color: '#1a1e24',
                  fontWeight: 900,
                  fontSize: '1.4rem',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mx: 'auto',
                  mb: 2,
                }}
              >
                2
              </Box>
              <Typography variant="h6" sx={{ fontWeight: 800, mb: 1 }}>
                Resolva no Modo Foco
              </Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                Utilize o cronômetro, faça anotações na lousa digital, consulte textos de apoio e treine a repetição ativa com cards 3D.
              </Typography>
            </Box>
          </Grid>

          <Grid item xs={12} md={4}>
            <Box sx={{ textAlign: 'center' }}>
              <Box
                sx={{
                  width: 52,
                  height: 52,
                  borderRadius: '50%',
                  backgroundColor: PALETTE_COLORS.primary,
                  color: '#1a1e24',
                  fontWeight: 900,
                  fontSize: '1.4rem',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  mx: 'auto',
                  mb: 2,
                }}
              >
                3
              </Box>
              <Typography variant="h6" sx={{ fontWeight: 800, mb: 1 }}>
                Analise & Exporte
              </Typography>
              <Typography variant="body2" sx={{ color: 'text.secondary' }}>
                Veja seu gabarito comentado, acompanhe seu percentil global, revise acertos/erros de flashcards e baixe relatórios em CSV.
              </Typography>
            </Box>
          </Grid>
        </Grid>
      </Paper>

      {/* 6. CTA FINAL BANNER */}
      <Paper
        elevation={0}
        sx={{
          p: { xs: 4, md: 6 },
          borderRadius: 1.5,
          textAlign: 'center',
          border: '1px solid',
          borderColor: PALETTE_COLORS.primary,
          bgcolor: isDark ? 'rgba(217, 183, 99, 0.06)' : 'rgba(217, 183, 99, 0.08)',
        }}
      >
        <Typography variant="h3" sx={{ fontWeight: 900, mb: 2, fontSize: { xs: '1.8rem', md: '2.5rem' } }}>
          Pronto para acelerar seus resultados?
        </Typography>
        <Typography variant="body1" sx={{ color: 'text.secondary', maxWidth: 620, mx: 'auto', mb: 4, fontSize: '1.1rem' }}>
          Comece agora mesmo a resolver questões, simulados e flashcards na plataforma. É gratuito, rápido e direto ao ponto.
        </Typography>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="center">
          <Button
            variant="contained"
            size="large"
            endIcon={<ArrowForwardIcon />}
            onClick={() => navigate('/questoes')}
            sx={{
              px: 4,
              py: 1.4,
              fontSize: '1rem',
              fontWeight: 700,
              borderRadius: 1,
              backgroundColor: PALETTE_COLORS.primary,
              color: '#1a1e24',
              '&:hover': {
                backgroundColor: '#c4a251',
              },
            }}
          >
            Começar a Praticar Agora
          </Button>
          <Button
            variant="contained"
            size="large"
            startIcon={<StyleOutlinedIcon />}
            onClick={() => navigate('/flashcards')}
            sx={{
              px: 3.5,
              py: 1.4,
              fontSize: '1rem',
              fontWeight: 700,
              borderRadius: 1,
              backgroundColor: PALETTE_COLORS.secondary,
              color: '#ffffff',
              '&:hover': {
                backgroundColor: '#4c92c9',
              },
            }}
          >
            Treinar Flashcards
          </Button>
          <Button
            variant="outlined"
            size="large"
            onClick={() => navigate('/provas')}
            sx={{
              px: 4,
              py: 1.4,
              fontSize: '1rem',
              fontWeight: 700,
              borderRadius: 1,
              borderColor: PALETTE_COLORS.primary,
              color: isDark ? '#ffffff' : PALETTE_COLORS.primary,
            }}
          >
            Ver Todas as Provas
          </Button>
        </Stack>
      </Paper>

      {/* Modal de Registro para Visitantes */}
      <RegisterModal
        open={openRegister}
        onClose={() => setOpenRegister(false)}
        onSwitchToLogin={() => setOpenRegister(false)}
      />
    </Box>
  );
};
